package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.Event;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.BeamWeapon;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.BeamData;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.raytrace.WeaponRaytracerImpl;
import org.luckyraven.bartizan.support.ShootingRange;
import org.luckyraven.bartizan.support.TickScheduler;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What one beam does to somebody it hits, from {@link BeamAction#fire} through the real raytracer.
 */
@DisplayName("BeamAction - the hit on a victim")
class BeamActionImpactTest {

	private final ShootingRange range     = new ShootingRange();
	private final TickScheduler scheduler = new TickScheduler();
	private final EffectRunner  effects   = mock(EffectRunner.class);
	private final List<Event>   events    = new ArrayList<>();

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	/** One level 1 shot: 6 damage, push 0.8, 40 fire ticks. */
	private void fireBeam() {
		BeamData beam = new BeamData(60, 0.3, 1, new BeamData.PierceData(-1, 0, 0.85),
		                             new BeamData.BeamDamageData(6, 5, 0, 0.8, 40), null,
		                             new BeamData.RenderData("none", "#FFFFFF", "none", 0.2, 0.5, 1), false);
		BeamWeapon weapon = new BeamWeapon(UUID.randomUUID(), "test_beam", "&fTest", WeaponType.BEAM, Material.IRON_HOE, 0,
		                                   (short) 100, List.of(), false, null, beam, null, null, null);
		WearableService wearables = mock(WearableService.class);
		when(wearables.applyWearableReduction(anyDouble(), any(), anyBoolean()))
				.thenAnswer(invocation -> invocation.getArgument(0));
		WeaponRaytracerImpl raytracer = new WeaponRaytracerImpl(wearables, mock(BlockDamageManager.class),
		                                                        mock(WeaponVisualSpawner.class), effects);
		WeaponService weaponService = mock(WeaponService.class);
		when(weaponService.getHeldHand(any(), any())).thenReturn(EquipmentSlot.HAND);

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager   pluginManager = mock(PluginManager.class);
			ServicesManager services      = mock(ServicesManager.class);
			doAnswer(invocation -> events.add(invocation.getArgument(0))).when(pluginManager).callEvent(any());
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
			bukkit.when(Bukkit::getServicesManager).thenReturn(services);
			bukkit.when(Bukkit::getScheduler).thenReturn(scheduler.scheduler());

			new BeamAction(mock(JavaPlugin.class), weapon, raytracer, weaponService, effects,
			               mock(BlockDamageManager.class)).fire(range.shooter(), 1);
		}
	}

	private long countedHits() {
		return events.stream().filter(WeaponEntityDamageEvent.class::isInstance).count();
	}

	private void assertUntouched(LivingEntity victim) {
		assertEquals(100.0, victim.getHealth(), 1e-9);
		assertEquals(0, countedHits());
		verify(victim, never()).setVelocity(any());
		verify(victim, never()).setFireTicks(anyInt());
		verify(effects, never()).run(any(), eq(EffectHook.ON_HIT), any());
	}

	@Test
	@DisplayName("an invulnerable villager is hit and stays invulnerable afterwards (BZ-RT-21)")
	void invulnerableFlag_sameAfterTheHit() {
		Villager villager = range.person(Villager.class, 10, 0);
		villager.setInvulnerable(true);

		fireBeam();

		assertEquals(94.0, villager.getHealth(), 1e-9);
		assertTrue(villager.isInvulnerable());
	}

	@Test
	@DisplayName("a refused hit (no-fight area, creative): no push, fire, sound or counted hit (BZ-FA-17)")
	void refusedHit_doesNothing() {
		Player victim = range.person(Player.class, 10, 0);
		when(victim.getHealth()).thenReturn(100.0);

		fireBeam();

		verify(victim).damage(anyDouble(), any());
		assertUntouched(victim);
	}

	@Test
	@DisplayName("a player in god mode: nothing at all (BZ-RT-34)")
	void godMode_doesNothing() {
		Player victim = range.person(Player.class, 10, 0);
		victim.setInvulnerable(true);

		fireBeam();

		assertUntouched(victim);
		assertTrue(victim.isInvulnerable());
	}

	@Test
	@DisplayName("a hit that landed: push, fire, sound and one counted hit")
	void landedHit() {
		Player victim = range.person(Player.class, 10, 0);

		fireBeam();

		assertEquals(94.0, victim.getHealth(), 1e-9);
		assertEquals(1, countedHits());
		verify(victim).setVelocity(any());
		assertEquals(40, victim.getFireTicks());
		verify(effects).run(any(), eq(EffectHook.ON_HIT), any());
	}

}
