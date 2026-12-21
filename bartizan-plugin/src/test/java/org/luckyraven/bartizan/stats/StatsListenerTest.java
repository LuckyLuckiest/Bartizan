package org.luckyraven.bartizan.stats;

import org.bukkit.Bukkit;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.Event;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.event.WeaponKillEntityEvent;
import org.luckyraven.bartizan.api.weapon.BodyZone;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.file.BartizanSettings;
import org.luckyraven.bartizan.listener.death.WeaponDeathListener;
import org.luckyraven.bartizan.raytrace.FatalDamageAttribution;
import org.luckyraven.bartizan.status.StatusEffectService;
import org.luckyraven.bartizan.weapon.WeaponManager;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BZ-HU-04 review: a Citizens player-NPC raises {@code PlayerDeathEvent} too, so the unconditional death count wrote
 * a stats file for every dying NPC's random uuid. {@code isNpc} is stubbed: {@code NpcSupport} needs Citizens.
 */
@DisplayName("StatsListener - damage and deaths")
class StatsListenerTest {

	@AfterEach
	void clearAttribution() {
		FatalDamageAttribution.clear();
	}

	@Test
	@DisplayName("a hit on a non-living entity (a car) counts nothing in the shooter's stats")
	void damageOnNonLivingEntity_notRecorded() {
		StatsService  statsService = mock(StatsService.class);
		StatsListener listener     = new StatsListener(statsService);

		listener.onDamage(damageOn(mock(RideableMinecart.class)));

		verify(statsService, never()).recordDamage(any(), any(), anyString(), anyDouble(), any(), anyDouble());
	}

	@Test
	@DisplayName("a hit on an armor stand (a LivingEntity in Bukkit, but an object) counts nothing")
	void damageOnArmorStand_notRecorded() {
		StatsService  statsService = mock(StatsService.class);
		StatsListener listener     = new StatsListener(statsService);

		listener.onDamage(damageOn(mock(ArmorStand.class)));

		verify(statsService, never()).recordDamage(any(), any(), anyString(), anyDouble(), any(), anyDouble());
	}

	@Test
	@DisplayName("a hit on a living entity is recorded as before")
	void damageOnLivingEntity_recorded() {
		StatsService  statsService = mock(StatsService.class);
		StatsListener listener     = new StatsListener(statsService);
		LivingEntity  mob          = mock(LivingEntity.class);
		WeaponEntityDamageEvent event = damageOn(mob);

		listener.onDamage(event);

		verify(statsService).recordDamage(event.getShooter(), mob, "rocket", 4.0, BodyZone.HEAD, 7.5);
	}

	@Test
	@DisplayName("a player who dies inside a car from another player's bullet is a kill for the shooter and a death "
			+ "for the victim, the same as on foot")
	void playerKilledInsideVehicle_countedAsKillAndDeath() throws ReflectiveOperationException {
		Field money = BartizanSettings.class.getDeclaredField("moneySymbol");
		money.setAccessible(true);
		money.set(null, "$");

		StatsService  statsService = mock(StatsService.class);
		StatsListener stats        = spy(new StatsListener(statsService));
		WeaponManager weaponManager = mock(WeaponManager.class);
		WeaponDeathListener deaths  = new WeaponDeathListener(weaponManager, mock(EffectRunner.class),
				mock(StatusEffectService.class));

		Weapon pistol = mock(Weapon.class);
		when(pistol.getName()).thenReturn("pistol");
		when(pistol.getDisplayName()).thenReturn("Pistol");
		when(pistol.pickDeathMessage()).thenReturn(Optional.of("%killer% shot %victim% with %item%"));
		when(weaponManager.getWeaponTemplate("pistol")).thenReturn(pistol);

		Player shooter = mock(Player.class);
		when(shooter.getUniqueId()).thenReturn(UUID.randomUUID());
		when(shooter.getName()).thenReturn("Shooter");
		Player victim = mock(Player.class);
		when(victim.getUniqueId()).thenReturn(UUID.randomUUID());
		when(victim.getName()).thenReturn("Victim");
		when(victim.isInsideVehicle()).thenReturn(true);
		when(victim.getVehicle()).thenReturn(mock(RideableMinecart.class));
		when(victim.getKiller()).thenReturn(shooter);
		doReturn(false).when(stats).isNpc(victim);

		PlayerDeathEvent death = mock(PlayerDeathEvent.class);
		when(death.getEntity()).thenReturn(victim);
		when(death.getDeathMessage()).thenReturn("Victim died");

		FatalDamageAttribution.set("pistol", shooter);
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
			doAnswer(inv -> {
				Event fired = inv.getArgument(0);
				if (fired instanceof WeaponKillEntityEvent kill) stats.onKill(kill);
				return null;
			}).when(pluginManager).callEvent(any());

			deaths.onPlayerDeath(death);
			stats.onDeath(death);
		}

		verify(statsService).recordKill(pistol, shooter, victim);
		verify(statsService).recordDeath(victim);
	}

	private static WeaponEntityDamageEvent damageOn(org.bukkit.entity.Entity entity) {
		return new WeaponEntityDamageEvent(mock(Weapon.class), entity, 4.0, mock(Player.class), "rocket",
				DamageKind.EXPLOSION, BodyZone.HEAD, 7.5);
	}

	@Test
	@DisplayName("a player-NPC death is not counted")
	void npcDeath_notRecorded() {
		StatsService  statsService = mock(StatsService.class);
		StatsListener listener     = spy(new StatsListener(statsService));
		Player        npc          = mock(Player.class);
		doReturn(true).when(listener).isNpc(npc);

		listener.onDeath(deathOf(npc));

		verify(statsService, never()).recordDeath(npc);
	}

	@Test
	@DisplayName("a real player's death is counted")
	void playerDeath_recorded() {
		StatsService  statsService = mock(StatsService.class);
		StatsListener listener     = spy(new StatsListener(statsService));
		Player        player       = mock(Player.class);
		doReturn(false).when(listener).isNpc(player);

		listener.onDeath(deathOf(player));

		verify(statsService).recordDeath(player);
	}

	private static PlayerDeathEvent deathOf(Player player) {
		PlayerDeathEvent event = mock(PlayerDeathEvent.class);
		when(event.getEntity()).thenReturn(player);
		return event;
	}

}
