package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.ThrowableWeapon;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ThrowableData;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.listener.projectile.CosmeticTag;
import org.luckyraven.bartizan.util.PotionEffectParser;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.wearable.WearableService;
import org.luckyraven.keystone.util.ParticleUtil;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("ThrowableAction - what a thrown thing does to people")
class ThrowableActionHitTest {

	private final EffectRunner effects = mock(EffectRunner.class);

	private ThrowableAction action(ThrowableWeapon weapon) {
		return new ThrowableAction(mock(JavaPlugin.class), weapon, mock(PluginFireRegistry.class), effects,
		                           mock(WeaponService.class));
	}

	private static ThrowableWeapon blade() {
		ThrowableWeapon weapon = WeaponFixtures.throwableWeapon(0);
		ExplosionData   hit    = new ExplosionData();
		hit.setRadius(0);
		hit.setDamage(14);
		weapon.setExplosionData(hit);
		return weapon;
	}

	private static Player victim(double before, double after) {
		Player victim = mock(Player.class);
		when(victim.getUniqueId()).thenReturn(UUID.randomUUID());
		when(victim.isValid()).thenReturn(true);
		when(victim.getGameMode()).thenReturn(GameMode.SURVIVAL);
		when(victim.getHealth()).thenReturn(before, after);
		when(victim.getVelocity()).thenReturn(new Vector());
		return victim;
	}

	@Test
	@DisplayName("BZ-FA-22: damage without a radius is a blade, everything else is not")
	void isBlade_onlyWithoutRadius() {
		ThrowableData data = new ThrowableData();
		ExplosionData hit  = blade().getExplosionData();
		assertTrue(ThrowableAction.isBlade(data, hit));

		hit.setRadius(4);
		assertFalse(ThrowableAction.isBlade(data, hit));
		hit.setRadius(0);
		hit.setDamage(0);
		assertFalse(ThrowableAction.isBlade(data, hit));
	}

	@Test
	@DisplayName("BZ-FA-22: it hits the first one on its way, not the thrower at launch and no spectator")
	void firstInPath_searchesTheWholeWay() {
		World  world   = mock(World.class);
		Player thrower = victim(20, 20), target = victim(20, 6), ghost = victim(20, 20);
		when(ghost.getGameMode()).thenReturn(GameMode.SPECTATOR);
		ArgumentCaptor<Predicate<Entity>> filter = ArgumentCaptor.captor();
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), org.mockito.AdditionalMatchers.eq(1.2, 1e-9), anyDouble(), filter.capture()))
				.thenReturn(new RayTraceResult(new Vector(), target));

		Location from = new Location(world, 0, 64, 0), to = new Location(world, 1.2, 64, 0);
		assertSame(target, ThrowableAction.firstInPath(from, to, thrower, 3));
		assertTrue(filter.getValue().test(target));
		assertFalse(filter.getValue().test(thrower));
		assertFalse(filter.getValue().test(ghost));
		assertFalse(filter.getValue().test(mock(Item.class)));

		assertNull(ThrowableAction.firstInPath(from, from.clone(), thrower, 3));
	}

	@Test
	@DisplayName("BZ-FA-22, BZ-FA-19: a landed throw counts with its effect, a refused one does nothing")
	void strike_countsOnlyWhenItLanded() {
		for (boolean lands : new boolean[]{true, false}) {
			ThrowableWeapon weapon  = blade();
			Player          thrower = victim(20, 20), target = victim(20, lands ? 6 : 20);
			try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
			     MockedStatic<WearableService> wearables = mockStatic(WearableService.class)) {
				PluginManager plugins = mock(PluginManager.class);
				bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);

				action(weapon).strike(target, thrower, new Location(mock(World.class), 0, 64, 0));

				verify(target).damage(14, thrower);
				if (lands) {
					verify(plugins).callEvent(any(WeaponEntityDamageEvent.class));
					verify(effects).run(eq(weapon), eq(EffectHook.ON_HIT), any());
				} else {
					verify(plugins, never()).callEvent(any());
				}
			}
		}
	}

	@Test
	@DisplayName("BZ-FA-30: a grenade in flight is never saved with the world")
	void spawnGrenadeItem_isNotSaved() {
		World world = mock(World.class);
		Item  item  = mock(Item.class);
		when(item.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
		when(world.dropItem(any(), any())).thenReturn(item);

		try (MockedStatic<CosmeticTag> tag = mockStatic(CosmeticTag.class)) {
			ThrowableAction.spawnGrenadeItem(world, new Location(world, 0, 64, 0), mock(ItemStack.class));
		}
		verify(item).setPersistent(false);
	}

	@Test
	@DisplayName("BZ-FA-25: who looks away from the flash gets a third of it")
	void flashShare_dependsOnTheLook() {
		World    world = mock(World.class);
		Location flash = new Location(world, 5, 64, 0);
		Location eye   = new Location(world, 0, 64, 0);

		eye.setDirection(new Vector(1, 0, 0));
		assertEquals(1.0, ThrowableAction.flashShare(eye, flash));
		eye.setDirection(new Vector(-1, 0, 0));
		assertEquals(1.0 / 3, ThrowableAction.flashShare(eye, flash));
		assertEquals(1.0, ThrowableAction.flashShare(eye, eye.clone()), "at the own feet");
	}

	@Test
	@DisplayName("BZ-FA-25, BZ-FA-19: no flash through a wall, in creative, or where it is refused")
	void detonateStun_wallCreativeRefused() {
		World    world  = mock(World.class);
		Location flash  = new Location(world, 0, 64, 0);
		Player   behind = victim(20, 19.999), creative = victim(20, 19.999), refused = victim(20, 20);
		when(creative.getGameMode()).thenReturn(GameMode.CREATIVE);
		int x = 1;
		for (Player each : List.of(behind, creative, refused)) {
			when(each.getLocation()).thenReturn(new Location(world, x, 64, 0));
			when(each.getEyeLocation()).thenReturn(new Location(world, x++, 65.6, 0));
		}
		// only the first of them stands behind a wall
		when(world.rayTraceBlocks(any(), any(), anyDouble(), any(), anyBoolean())).thenAnswer(
				call -> call.<Double>getArgument(2) < 2 ? new RayTraceResult(new Vector()) : null);
		when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
				.thenReturn(List.<Entity>of(behind, creative, refused));

		ThrowableData data = new ThrowableData();
		data.setExplosionRadius(6);
		Player thrower = victim(20, 20);
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
		     MockedStatic<ParticleUtil> particles = mockStatic(ParticleUtil.class);
		     MockedStatic<PotionEffectParser> parser = mockStatic(PotionEffectParser.class)) {
			bukkit.when(Bukkit::getServicesManager).thenReturn(mock(ServicesManager.class));
			parser.when(() -> PotionEffectParser.parseList(any())).thenReturn(List.of(mock(PotionEffect.class)));
			action(blade()).detonateStun(flash, data, thrower, world);
		}

		verify(behind, never()).damage(anyDouble(), any());
		verify(creative, never()).damage(anyDouble(), any());
		verify(refused).damage(anyDouble(), eq(thrower));
		for (LivingEntity each : List.of(behind, creative, refused)) verify(each, never()).addPotionEffect(any());
	}

	@Test
	@DisplayName("a molotov bursts at people, not at an armour stand or a spectator")
	void contact_peopleOnly() {
		Item   bottle  = mock(Item.class);
		Player thrower = mock(Player.class), ghost = mock(Player.class);
		when(ghost.getGameMode()).thenReturn(GameMode.SPECTATOR);

		when(bottle.getNearbyEntities(0.6, 0.6, 0.6)).thenReturn(List.of(mock(ArmorStand.class), ghost, thrower));
		assertFalse(ThrowableAction.hasNearbyLivingEntity(bottle, thrower, 3));

		when(bottle.getNearbyEntities(0.6, 0.6, 0.6)).thenReturn(List.of(mock(LivingEntity.class)));
		assertTrue(ThrowableAction.hasNearbyLivingEntity(bottle, thrower, 3));
	}

}
