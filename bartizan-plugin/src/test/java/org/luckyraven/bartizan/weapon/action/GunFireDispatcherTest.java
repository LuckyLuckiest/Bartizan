package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.ProjectileType;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.DurabilityData;
import org.luckyraven.bartizan.api.weapon.dto.ProjectileData;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.util.ServerTick;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.keystone.timer.CountdownTimer;
import org.mockito.MockedConstruction;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@DisplayName("GunFireDispatcher")
class GunFireDispatcherTest {

	private final JavaPlugin    plugin        = mock(JavaPlugin.class);
	private final WeaponService weaponService = mock(WeaponService.class);
	private final Player        player        = mock(Player.class);

	private static GunWeapon gun(int perShot, int cooldown, SelectiveFire mode, int consumeOnTime) {
		ProjectileData projectile = ProjectileData.builder()
				.speed(3.0)
				.type(ProjectileType.BULLET)
				.damage(5.0)
				.consumed(1)
				.perShot(perShot)
				.fireRate(1200.0 / cooldown)
				.distance(60)
				.build();
		GunWeapon gun = new GunWeapon(UUID.randomUUID(), "test_gun", "&fTest Gun", WeaponType.GUN, Material.IRON_HOE,
		                              0, (short) 100, List.of(), false, null, mode, 0, projectile,
		                              WeaponFixtures.instantReload(), WeaponFixtures.ammoData(30, 1, 30));
		DurabilityData durability = new DurabilityData();
		durability.setConsumeOnTime(consumeOnTime);
		gun.setDurabilityData(durability);
		return gun;
	}

	private void shoot(GunWeapon gun) {
		GunFireDispatcher.shoot(plugin, weaponService, gun, mock(WeaponRaytracer.class), mock(EffectRunner.class),
		                        player);
	}

	// BZ-EV-06

	@Test
	@DisplayName("Consume_On_Time keeps one pending countdown per weapon, and re-arms once it has run")
	@SuppressWarnings("unchecked")
	void consumeOnTime_oneCountdownPerWeapon() {
		GunWeapon gun = gun(1, 4, SelectiveFire.SINGLE, 100);

		List<Consumer<CountdownTimer>> ends = new ArrayList<>();
		try (MockedConstruction<GunAction> ignored = mockConstruction(GunAction.class);
		     MockedConstruction<CountdownTimer> timers = mockConstruction(CountdownTimer.class,
				     (timer, context) -> ends.add((Consumer<CountdownTimer>) context.arguments().get(6)))) {
			shoot(gun);
			shoot(gun);
			shoot(gun);

			assertEquals(1, timers.constructed().size(), "every shot stacked its own countdown");

			ends.get(0).accept(timers.constructed().get(0));
			verify(weaponService).replaceHeldWeapon(player, gun, null);

			shoot(gun);
			assertEquals(2, timers.constructed().size(), "a shot after the countdown ran starts a fresh one");
		}
	}

	// BZ-CF-21, BZ-EV-07: the fire clock

	/** The ticks a gun of this rate fires on while the trigger is held from tick 100 for {@code ticks} ticks. */
	private static List<Long> held(UUID gun, double rate, int ticks) {
		List<Long> shots = new ArrayList<>();
		for (long tick = 0; tick < ticks; tick++) {
			if (GunFireDispatcher.tryFire(gun, 100 + tick, 1200 / rate, 0)) shots.add(tick);
		}
		return shots;
	}

	@Test
	@DisplayName("700 rounds a minute stay 700: the parts of a tick add up")
	void clock_keepsTheRealRate() {
		assertEquals(List.of(0L, 2L, 4L, 6L, 7L, 9L, 11L, 12L, 14L), held(UUID.randomUUID(), 700, 16));
		for (int rate : new int[]{40, 265, 450, 600, 700, 750, 800, 1100, 1200}) {
			assertEquals(rate, held(UUID.randomUUID(), rate, 1200).size(), 1, "rate " + rate);
		}
	}

	@Test
	@DisplayName("two click packets in one tick are one shot, and a gun that rested gets no shots for free")
	void clock_noFreeShots() {
		UUID gun = UUID.randomUUID();
		assertTrue(GunFireDispatcher.tryFire(gun, 100, 1200 / 700.0, 0));
		assertFalse(GunFireDispatcher.tryFire(gun, 100, 1200 / 700.0, 0));

		assertTrue(GunFireDispatcher.tryFire(gun, 500, 1200 / 700.0, 0));
		assertFalse(GunFireDispatcher.tryFire(gun, 501, 1200 / 700.0, 0));
	}

	@Test
	@DisplayName("a click up to one tick early counts, but does not make the gun faster")
	void clock_earlyClick() {
		UUID gun   = UUID.randomUUID();
		int  shots = 0;
		for (long tick = 0; tick < 1200; tick++) if (GunFireDispatcher.tryFire(gun, 100 + tick, 3, 1)) shots++;

		assertEquals(400, shots, 1);
	}

	@Test
	@DisplayName("a burst locks for its rounds and a pause of two more")
	void clock_burst() {
		GunWeapon burst = gun(3, 2, SelectiveFire.BURST, -1);

		assertTrue(GunFireDispatcher.tryFire(burst, 0));
		int waited = 0;
		do {
			ServerTick.advance(1);
			waited++;
		} while (!GunFireDispatcher.tryFire(burst, 0));

		assertEquals(10, waited, "(3 + 2) rounds of 2 ticks");
	}

	// BZ-FA-12

	@Test
	@DisplayName("an expired fire-rate lock is dropped by the next lock, whatever happened to its weapon")
	@SuppressWarnings("unchecked")
	void lock_prunesExpiredLocks() throws ReflectiveOperationException {
		UUID expired = UUID.randomUUID();
		UUID live    = UUID.randomUUID();
		GunFireDispatcher.lock(expired, 0);

		GunFireDispatcher.lock(live, 20);

		Field field = GunFireDispatcher.class.getDeclaredField("pressLockUntilMillis");
		field.setAccessible(true);
		Map<UUID, Long> locks = (Map<UUID, Long>) field.get(null);
		assertFalse(locks.containsKey(expired), "an expired lock outlived the next lock call");
		assertTrue(GunFireDispatcher.isLocked(live));
	}

	@Test
	@DisplayName("a click that cannot shoot costs no shot: gun not ready after zooming, or empty")
	void clock_countsRealShotsOnly() {
		GunWeapon awp = spy(gun(1, 34, SelectiveFire.SINGLE, -1));
		doReturn(true).when(awp).isShootLocked();
		assertFalse(GunFireDispatcher.tryFire(awp, 1));
		assertFalse(GunFireDispatcher.isReady(awp));
		doReturn(false).when(awp).isShootLocked();
		assertTrue(GunFireDispatcher.isReady(awp));

		awp.setCurrentMagCapacity(0);
		assertTrue(GunFireDispatcher.tryFire(awp, 1), "the empty click");
		assertFalse(GunFireDispatcher.tryFire(awp, 1), "but not in every tick");
		awp.setCurrentMagCapacity(5);
		assertTrue(GunFireDispatcher.tryFire(awp, 1), "loaded: it shoots at once");
		assertFalse(GunFireDispatcher.isReady(awp), "and now it waits");
	}

}
