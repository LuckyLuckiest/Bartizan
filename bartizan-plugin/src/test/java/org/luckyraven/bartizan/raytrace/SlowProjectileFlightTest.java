package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.ProjectileType;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.MuzzleOffsetData;
import org.luckyraven.bartizan.api.weapon.dto.ProjectileData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.support.ShootingRange;
import org.luckyraven.bartizan.support.TickScheduler;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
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
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The flight of a rocket or flare from {@link WeaponShooting#fire} to its end, over a {@link ShootingRange} and a
 * hand-cranked scheduler. The visual is an entity of the game: every tick it moves by its own velocity, and touching a
 * wall removes it.
 */
@DisplayName("Rocket and flare flight")
class SlowProjectileFlightTest {

	private final ShootingRange  range     = new ShootingRange();
	private final TickScheduler  scheduler = new TickScheduler();
	private final List<Location> blasts    = new ArrayList<>();
	private final Player         shooter   = range.shooter();

	private Entity   visual;
	private Location visualAt;
	private Location spawnedAt;
	private Vector   visualVelocity = new Vector();
	private boolean  visualGone;
	private boolean  worldGone;
	private double   wallX          = Double.MAX_VALUE;

	private Object previousHandler;

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private static Field handlerInstance() throws ReflectiveOperationException {
		Field instance = ExplosionHandler.class.getDeclaredField("instance");
		instance.setAccessible(true);
		return instance;
	}

	@BeforeEach
	void recordBlasts() throws ReflectiveOperationException {
		ExplosionHandler handler = mock(ExplosionHandler.class);
		doAnswer(invocation -> {
			blasts.add(invocation.<Location>getArgument(2).clone());
			return null;
		}).when(handler).explode(any(), any(), any(), any(), anyInt());
		previousHandler = handlerInstance().get(null);
		handlerInstance().set(null, handler);

		visual(mock(Fireball.class), Fireball.class);
		visual(mock(Firework.class), Firework.class);
	}

	@AfterEach
	void restoreHandler() throws ReflectiveOperationException {
		handlerInstance().set(null, previousHandler);
	}

	private <T extends Entity> void visual(T entity, Class<T> type) {
		when(range.world().spawn(any(Location.class), eq(type))).thenAnswer(invocation -> {
			visual    = entity;
			spawnedAt = invocation.<Location>getArgument(0).clone();
			visualAt  = spawnedAt.clone();
			return entity;
		});
		when(entity.isDead()).thenAnswer(invocation -> visualGone);
		when(entity.isValid()).thenAnswer(invocation -> !visualGone);
		when(entity.teleport(any(Location.class))).thenAnswer(invocation -> {
			visualAt = invocation.<Location>getArgument(0).clone();
			return true;
		});
		doAnswer(invocation -> {
			visualVelocity = invocation.<Vector>getArgument(0).clone();
			return null;
		}).when(entity).setVelocity(any(Vector.class));
		doAnswer(invocation -> visualGone = true).when(entity).remove();
	}

	private GunWeapon slowGun(ProjectileType type, double speed) {
		return slowGun(type, speed, null);
	}

	private GunWeapon slowGun(ProjectileType type, double speed, Particle trail) {
		ProjectileData projectile = ProjectileData.builder()
		                                          .speed(speed)
		                                          .type(type)
		                                          .damage(30)
		                                          .perShot(1)
		                                          .distance(80)
		                                          .trail(trail)
		                                          .build();
		GunWeapon gun = new GunWeapon(UUID.randomUUID(), "test_launcher", "&fTest", WeaponType.GUN, Material.IRON_HOE,
		                              0, (short) 100, List.of(), false, null, SelectiveFire.SINGLE, 0, projectile,
		                              WeaponFixtures.instantReload(), WeaponFixtures.ammoData(1, 1, 1));
		ExplosionData explosion = new ExplosionData();
		explosion.setRadius(4);
		explosion.setDamage(20);
		gun.setExplosionData(explosion);
		return gun;
	}

	private void wallAt(double x) {
		wallX = x;
		range.wall(Material.STONE, x, x + 1);
	}

	/** Fires and lets the game run for {@code ticks}: scheduler first, then the entities. */
	private void fire(GunWeapon gun, int ticks) {
		WearableService wearables = mock(WearableService.class);
		when(wearables.applyWearableReduction(anyDouble(), any(), anyBoolean()))
				.thenAnswer(invocation -> invocation.getArgument(0));
		WeaponRaytracerImpl raytracer = new WeaponRaytracerImpl(wearables, mock(BlockDamageManager.class),
		                                                        new WeaponVisualSpawner(), mock(EffectRunner.class));

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
			bukkit.when(Bukkit::getScheduler).thenReturn(scheduler.scheduler());
			bukkit.when(() -> Bukkit.getWorld((UUID) any())).thenAnswer(call -> worldGone ? null : range.world());

			WeaponShooting.fire(mock(JavaPlugin.class), raytracer, shooter, gun, mock(EffectRunner.class));
			for (int i = 0; i < ticks; i++) {
				tickVisual();
				scheduler.tick();
			}
		}
	}

	private void tickVisual() {
		if (visualGone) return;

		visualAt.add(visualVelocity);
		if (visualAt.getX() >= wallX) visualGone = true;
	}

	@Test
	@DisplayName("a rocket explodes at the wall, however near it is (BZ-RT-31)")
	void rocket_explodesAtTheWall() {
		wallAt(2);

		fire(slowGun(ProjectileType.ROCKET, 3), 10);

		assertEquals(1, blasts.size());
		assertEquals(2.0, blasts.get(0).getX(), 1e-6);
	}

	@Test
	@DisplayName("a wall the visual would have reached alone before the second step: the blast is there too (BZ-RT-31)")
	void rocket_explodesAtTheWallOfTheSecondStep() {
		wallAt(5);

		fire(slowGun(ProjectileType.ROCKET, 3), 10);

		assertEquals(1, blasts.size());
		assertEquals(5.0, blasts.get(0).getX(), 1e-6);
	}

	@Test
	@DisplayName("the visual died on the person in front: the step is traced all the same and the direct hit lands (BZ-RT-31)")
	void visualGoneBeforeTheFirstStep_directHitLands() {
		LivingEntity person = range.person(LivingEntity.class, 2, 0);
		GunWeapon    rocket = slowGun(ProjectileType.ROCKET, 3);
		visualGone = true;

		fire(rocket, 10);

		verify(person, times(1)).damage(eq(30.0), any());
		assertEquals(1, blasts.size());
		assertEquals(1.4, blasts.get(0).getX(), 1e-6);
	}

	@Test
	@DisplayName("a world that unloads in mid-air ends the flight: no blast, no error, no task left")
	void worldUnloadsInMidAir_endsTheFlight() {
		when(range.world().getPlayers()).thenAnswer(invocation -> List.of());
		fire(slowGun(ProjectileType.ROCKET, 3), 4);

		worldGone = true;
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(() -> Bukkit.getWorld((UUID) any())).thenReturn(null);
			bukkit.when(Bukkit::getScheduler).thenReturn(scheduler.scheduler());
			scheduler.tick();
		}

		assertTrue(blasts.isEmpty());
		assertEquals(0, scheduler.pending());
	}

	@Test
	@DisplayName("a visual removed in mid-air ends the flight: one blast there, no task left")
	void visualRemovedInMidAir_endsTheFlight() {
		GunWeapon rocket = slowGun(ProjectileType.ROCKET, 3);
		when(range.world().getPlayers()).thenAnswer(invocation -> List.of());

		fire(rocket, 4);
		assertTrue(blasts.isEmpty());
		assertEquals(1, scheduler.pending());

		double reached = visualAt.getX();
		visualGone = true;
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
			bukkit.when(Bukkit::getScheduler).thenReturn(scheduler.scheduler());
			bukkit.when(() -> Bukkit.getWorld((UUID) any())).thenAnswer(call -> worldGone ? null : range.world());
			scheduler.tick();
			scheduler.tick();
		}

		assertEquals(1, blasts.size());
		assertEquals(reached, blasts.get(0).getX(), 3.01);
		assertEquals(0, scheduler.pending());
	}

	private void assertBlastAt(double x, double y, double z) {
		assertEquals(1, blasts.size());
		assertEquals(x, blasts.get(0).getX(), 0.02, "x");
		assertEquals(y, blasts.get(0).getY(), 0.02, "y");
		assertEquals(z, blasts.get(0).getZ(), 0.02, "z");
	}

	@Test
	@DisplayName("a rocket leaves from the muzzle and lands under the crosshair (BZ-RT-32)")
	void rocket_landsUnderTheCrosshair() {
		wallAt(23.5);

		fire(slowGun(ProjectileType.ROCKET, 3), 20);

		assertEquals(0.36, spawnedAt.distance(shooter.getEyeLocation()), 0.01, "starts at the muzzle");
		assertBlastAt(23.5, ShootingRange.EYE_HEIGHT, 0);
	}

	@Test
	@DisplayName("aimed at somebody in front of a far wall: under the crosshair at the person, not only at the wall (BZ-RT-32)")
	void rocket_aimedAtAPerson() {
		wallAt(40);
		LivingEntity person = range.person(LivingEntity.class, 8, 0);

		fire(slowGun(ProjectileType.ROCKET, 3), 20);

		verify(person, times(1)).damage(eq(30.0), any());
		assertBlastAt(7.4, ShootingRange.EYE_HEIGHT, 0);
	}

	@Test
	@DisplayName("aimed at the floor: lands at the aimed spot, not short of it (BZ-RT-32)")
	void rocket_aimedAtTheFloor() {
		range.block(Material.STONE, new BoundingBox(-50, -1, -50, 50, 0, 50));
		when(shooter.getEyeLocation())
				.thenAnswer(invocation -> new Location(range.world(), 0, ShootingRange.EYE_HEIGHT, 0, -90F, 10F));

		fire(slowGun(ProjectileType.ROCKET, 3), 20);

		assertBlastAt(ShootingRange.EYE_HEIGHT / Math.tan(Math.toRadians(10)), 0, 0);
	}

	@Test
	@DisplayName("with the muzzle beyond a thin wall the rocket starts at the eye and explodes on the wall (BZ-RT-32)")
	void rocket_againstAThinWall() {
		range.wall(Material.IRON_BARS, 0.4, 0.5);
		LivingEntity behindTheWall = range.person(LivingEntity.class, 6, 0);
		GunWeapon    rocket        = slowGun(ProjectileType.ROCKET, 3);
		MuzzleOffsetData.Offset longBarrel = new MuzzleOffsetData.Offset(0.3, -0.2, 2.0);
		rocket.setMuzzleOffsetData(new MuzzleOffsetData(longBarrel, longBarrel, longBarrel));

		fire(rocket, 20);

		assertEquals(0.0, spawnedAt.distance(shooter.getEyeLocation()), 1e-9);
		assertBlastAt(0.4, ShootingRange.EYE_HEIGHT, 0);
		verify(behindTheWall, never()).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("the trail of a flare is sent over the long distance, that of a rocket is not (BZ-CF-25)")
	void flareTrail_seenFromAfar() {
		fire(slowGun(ProjectileType.FLARE, 2, Particle.FLAME), 5);

		verify(range.world(), times(4)).spawnParticle(eq(Particle.FLAME), any(Location.class), intThat(count -> count > 1),
		                                              anyDouble(), anyDouble(), anyDouble(), anyDouble(), isNull(),
		                                              eq(true));
		verify(range.world(), never()).spawnParticle(any(Particle.class), any(Location.class), anyInt());
	}

	@Test
	@DisplayName("a rocket with a trail keeps its one particle a tick")
	void rocketTrail_unchanged() {
		fire(slowGun(ProjectileType.ROCKET, 3, Particle.FLAME), 5);

		verify(range.world(), times(4)).spawnParticle(eq(Particle.FLAME), any(Location.class), eq(1));
	}

}
