package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.ThrowableWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ThrowableData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.weapon.action.ThrowableAction;
import org.luckyraven.keystone.util.ParticleUtil;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Review R2 (0.6.3): car balance stays as in 0.6.2 until the owner rules on it. A rocket's blast fires nothing for a
 * non-living entity; a grenade fires one full-damage {@link DamageKind#EXPLOSION} {@link WeaponEntityDamageEvent} for
 * each non-living entity in range before its blast, as it did in 0.6.2. A living victim is unchanged.
 */
@DisplayName("ExplosionHandler.explode - non-living entities in the blast")
class ExplosionHandlerNonLivingTest {

	private final World               world        = mock(World.class);
	private final WeaponVisualSpawner visuals      = mock(WeaponVisualSpawner.class);
	private final Player              shooter      = mock(Player.class);
	private final Weapon              weapon       = mock(Weapon.class);
	private final Location            centre       = new Location(world, 0, 64, 0);
	private final List<Event>         events       = new ArrayList<>();

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private ExplosionHandler handler() {
		WeaponRaytracer raytracer = mock(WeaponRaytracer.class);
		when(raytracer.getVisualSpawner()).thenReturn(visuals);
		when(weapon.getName()).thenReturn("test_rocket");
		return new ExplosionHandler(mock(JavaPlugin.class), raytracer, mock(BlockDamageManager.class),
		                            mock(EffectRunner.class));
	}

	private static ExplosionData data(ExplosionData.Exposure exposure) {
		ExplosionData data = new ExplosionData();
		data.setRadius(5);
		data.setDamage(50);
		data.setExposure(exposure);
		return data;
	}

	private <T extends Entity> T entity(Class<T> type, double x) {
		T entity = mock(type);
		when(entity.getLocation()).thenReturn(new Location(world, x, 64, 0));
		when(entity.getBoundingBox()).thenReturn(new BoundingBox(x - 0.5, 64, -0.5, x + 0.5, 64.7, 0.5));
		when(entity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
		return entity;
	}

	private void explode(ExplosionData data, Entity... nearby) {
		when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
				.thenReturn(List.of(nearby));
		try (MockedStatic<ParticleUtil> particles = mockStatic(ParticleUtil.class);
		     MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
			doAnswer(invocation -> events.add(invocation.getArgument(0))).when(pluginManager).callEvent(any());

			handler().explode(weapon, data, centre, shooter, 0);
		}
	}

	private List<WeaponEntityDamageEvent> damageEvents() {
		return events.stream()
		             .filter(WeaponEntityDamageEvent.class::isInstance)
		             .map(WeaponEntityDamageEvent.class::cast)
		             .toList();
	}

	@Test
	@DisplayName("a rocket's blast fires nothing for a minecart in range, as in 0.6.2")
	void minecartInRocketBlast_nothing() {
		explode(data(ExplosionData.Exposure.DISTANCE), entity(Minecart.class, 2));

		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("a living victim's blast damage is unchanged: 50 at 2 of 5 blocks is 30, then one event")
	void livingVictim_unchanged() {
		Zombie zombie = entity(Zombie.class, 2);
		when(zombie.isValid()).thenReturn(true);
		when(zombie.getHealth()).thenReturn(20.0, 10.0);

		explode(data(ExplosionData.Exposure.DISTANCE), zombie);

		verify(zombie).damage(30.0, shooter);
		assertEquals(1, damageEvents().size());
		assertEquals(30.0, damageEvents().get(0).getDamage(), 1e-9);
	}

	@Test
	@DisplayName("a grenade fires one full-damage EXPLOSION event for a minecart in range, as in 0.6.2")
	void grenade_fullDamageEventForMinecart() throws Exception {
		ThrowableData throwable = new ThrowableData();
		throwable.setFuseTime(60);
		throwable.setExplosionRadius(5.0);
		throwable.setExplosionDamage(50);
		ThrowableWeapon grenade = new ThrowableWeapon(UUID.randomUUID(), "test_grenade", "&fTest Grenade",
		                                              WeaponType.THROWABLE, Material.IRON_HOE, 0, (short) 1, List.of(),
		                                              false, null, throwable, null, null);
		grenade.getExplosionData().setRadius(5);
		grenade.getExplosionData().setDamage(50);
		ThrowableAction action = new ThrowableAction(mock(JavaPlugin.class), grenade, mock(PluginFireRegistry.class),
		                                             mock(EffectRunner.class), mock(WeaponService.class));
		Minecart cart = entity(Minecart.class, 2);
		when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
				.thenReturn(List.of(cart));

		ExplosionHandler blast = mock(ExplosionHandler.class);
		Field instance = ExplosionHandler.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object previous = instance.get(null);
		instance.set(null, blast);

		Method detonate = ThrowableAction.class.getDeclaredMethod("detonate", Location.class, ThrowableData.class,
		                                                          Player.class, World.class);
		detonate.setAccessible(true);
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

			detonate.invoke(action, centre, throwable, shooter, world);

			ArgumentCaptor<WeaponEntityDamageEvent> hit = ArgumentCaptor.forClass(WeaponEntityDamageEvent.class);
			verify(pluginManager).callEvent(hit.capture());
			assertSame(cart, hit.getValue().getEntity());
			assertEquals(DamageKind.EXPLOSION, hit.getValue().kind());
			assertEquals(50.0, hit.getValue().getDamage(), 1e-9);
			verify(blast).explode(eq(grenade), any(ExplosionData.class), eq(centre), eq(shooter), anyInt());
		} finally {
			instance.set(null, previous);
		}
	}

}
