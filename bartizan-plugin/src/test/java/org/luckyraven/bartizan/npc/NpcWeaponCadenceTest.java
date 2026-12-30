package org.luckyraven.bartizan.npc;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.util.ServerTick;
import org.luckyraven.bartizan.weapon.WeaponManager;
import org.luckyraven.keystone.timer.SequenceTimer;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * When a computer player fires: {@code Npc.Rounds} for one pull of the trigger, each as soon as the fire clock of the gun
 * allows it, then {@code Npc.Pause}. The controller keeps its two Bukkit-touching side effects behind package-private
 * hooks ({@code fireRound} and {@code scheduleBurst}), so this runs without a server and without a real timer.
 */
class NpcWeaponCadenceTest {

	private static final double NO_RATE_SCALING = 1.0;

	@Test
	void oneRound_firesOnceAndWaitsThePause() {
		RecordingController controller = newController(mockGun(1, 12), NO_RATE_SCALING);
		LivingEntity        target     = mock(LivingEntity.class);

		assertTrue(controller.tryFire(target));
		assertFalse(controller.tryFire(target), "a second pull within the pause must return false");
		assertEquals(1, controller.fireRoundCalls);

		assertEquals(12, busyTicks(controller), "Npc.Pause of the gun file");
		assertTrue(controller.tryFire(target));
		assertEquals(2, controller.fireRoundCalls);
	}

	@Test
	void pause_growsForAnEasyNpc_andHasAFloor() {
		assertEquals(18, pauseOf(12, 1.5), "an easy cop waits longer");
		assertEquals(6, pauseOf(12, 0.5));
		assertEquals(5, pauseOf(7, 0.5), "never shorter than 5");
		assertEquals(3, pauseOf(3, 0.5), "unless the file itself says so");
	}

	@Test
	void severalRounds_oneScheduleWhateverTheModeIs() {
		for (SelectiveFire mode : SelectiveFire.values()) {
			GunWeapon gun = mockGun(3, 16);
			when(gun.getCurrentSelectiveFire()).thenReturn(mode);
			RecordingController controller = newController(liveShooterAt(-90f), gun);
			LivingEntity        target     = liveTarget(new AtomicReference<>(eyeAt(10, 0)));

			assertTrue(controller.tryFire(target));
			assertFalse(controller.tryFire(target));
			assertEquals(1, controller.scheduleBurstCalls, "one pull of the trigger");
			assertEquals(3, controller.lastBurstRounds);
			assertEquals(16, busyTicks(controller));

			assertFalse(controller.tryFire(target), "the pause is over, but the first burst still runs");
			controller.burstRounds = 0;
			assertTrue(controller.tryFire(target));
		}
	}

	@Test
	void rounds_followTheFireClockOfTheGun() {
		// 600 rounds a minute = every second tick
		GunWeapon           gun        = mockGun(3, 16);
		RecordingController controller = burst(gun, liveShooterAt(-90f));

		List<Integer> shots = new ArrayList<>();
		boolean       more  = true;
		for (int tick = 0; more && tick < 20; tick++) {
			int before = controller.fireRoundCalls;
			more = controller.burstTick(gun);
			if (controller.fireRoundCalls > before) shots.add(tick);
			ServerTick.advance(1);
		}

		assertEquals(List.of(0, 2, 4), shots, "three rounds, then the burst is over");
	}

	@Test
	void isShooterGone_reflectsShooterValidity_notJustCachedAtScheduling() {
		// bug docket BZ-NU-04: performBurstFire schedules perShot rounds over several ticks via a SequenceTimer;
		// Keystone's AbstractNpc.destroy() calls onDestroy() then despawns/destroys the entity in the SAME call,
		// before any pending interval elapses, so a still-running round must notice a dead/removed shooter itself.
		// isShooterGone() is the extracted decision scheduleBurst's per-round task checks — kept here (rather than
		// exercising the real SequenceTimer scheduling) for the same reason RecordingController stubs
		// scheduleBurst entirely: no live Bukkit scheduler in this test (bartizan.md B20 watch-out).
		JavaPlugin   plugin  = mock(JavaPlugin.class);
		LivingEntity shooter = mock(LivingEntity.class);
		GunWeapon    gun     = mockGun(3, 16);
		RecordingController controller =
				new RecordingController(plugin, shooter, gun, NO_RATE_SCALING, 15.0, mock(EffectRunner.class));

		when(shooter.isValid()).thenReturn(true);
		assertFalse(controller.isShooterGone(), "a live shooter must not stop an in-flight burst");

		when(shooter.isValid()).thenReturn(false);
		assertTrue(controller.isShooterGone(),
		          "isValid() false (dead, despawned, or destroy()'d) must stop the remaining burst rounds");
	}

	@Test
	void burstTick_deadShooter_endsTheBurstWithoutFiring() {
		// BZ-NU-04: the guard itself, not just isShooterGone() - deleting it from the scheduled round must fail here
		LivingEntity        shooter    = liveShooterAt(-90f);
		GunWeapon           gun        = mockGun(3, 16);
		RecordingController controller = burst(gun, shooter);

		when(shooter.isValid()).thenReturn(false);

		assertFalse(controller.burstTick(gun));
		assertEquals(0, controller.fireRoundCalls, "a dead/destroyed NPC must not fire the rest of its burst");
		verify(shooter, never()).setRotation(anyFloat(), anyFloat());
	}

	// ── 0.6.0: server-tick cadence, isReloading, burst re-aim ───────────────────────────────────────────────────

	@Test
	void tickElapsed_subtractsServerTicks() {
		// a pause of 12 server ticks
		RecordingController controller = newController(mockGun(1, 12), NO_RATE_SCALING);
		assertTrue(controller.tryFire(mock(LivingEntity.class)));

		controller.tick(10);
		assertTrue(controller.isBusy(), "10 of 12 server ticks elapsed: still busy");
		controller.tick(0);
		assertTrue(controller.isBusy(), "a zero-tick call (Keystone carries a fire-rate-scale fraction) subtracts nothing");
		controller.tick(2);
		assertFalse(controller.isBusy(), "12 of 12 server ticks elapsed: ready");
	}

	@Test
	void fireRateScaleEqualToAiTickRate_reproducesThe05xCadence() {
		// migration.md §16: Keystone passes aiTickRate / fireRateScale server ticks per AI tick, so a scale equal to
		// the AI tick rate hands tick(int) exactly 1 - the same one-per-AI-tick decrement 0.5.x's tick() made.
		int aiTickRate = 10;
		RecordingController legacy   = newController(mockGun(1, 20), NO_RATE_SCALING);
		RecordingController parity   = newController(mockGun(1, 20), NO_RATE_SCALING);
		RecordingController unscaled = newController(mockGun(1, 20), NO_RATE_SCALING);
		LivingEntity target = mock(LivingEntity.class);
		assertTrue(legacy.tryFire(target));
		assertTrue(parity.tryFire(target));
		assertTrue(unscaled.tryFire(target));

		int legacyAiTicks = 0, parityAiTicks = 0, unscaledAiTicks = 0;
		while (legacy.isBusy()) { legacy.tick(); legacyAiTicks++; }
		while (parity.isBusy()) { parity.tick((int) (aiTickRate / (double) aiTickRate)); parityAiTicks++; }
		while (unscaled.isBusy()) { unscaled.tick(aiTickRate); unscaledAiTicks++; }

		assertEquals(20, legacyAiTicks);
		assertEquals(legacyAiTicks, parityAiTicks, "scale = aiTickRate keeps the 0.5.x time between shots");
		assertEquals(2, unscaledAiTicks, "the default scale 1.0 fires 10x faster on a 10-tick AI clock");
	}

	@Test
	void tickNoArg_stillOnePerCall() {
		RecordingController controller = newController(mockGun(1, 6), NO_RATE_SCALING);
		assertTrue(controller.tryFire(mock(LivingEntity.class)));

		for (int i = 0; i < 5; i++) controller.tick();
		assertTrue(controller.isBusy(), "tick() still takes exactly one tick off");
		controller.tick();
		assertFalse(controller.isBusy());
	}

	@Test
	void isReloading_mirrorsWeapon() {
		GunWeapon           gun        = mockGun(1, 6);
		RecordingController controller = newController(gun, NO_RATE_SCALING);

		assertFalse(controller.isReloading());
		when(gun.isReloading()).thenReturn(true);
		assertTrue(controller.isReloading());
	}

	@Test
	void burstTick_reaimsAtStoredTargetWithSameOffset() {
		LivingEntity shooter = mock(LivingEntity.class);
		when(shooter.isValid()).thenReturn(true);
		GunWeapon           gun        = mockGun(3, 16);
		RecordingController controller = newController(shooter, gun);

		// Keystone's faceTarget left the shooter 10 degrees off a target due east (yaw -90): that is the aim error.
		stubFacing(shooter, -80f);
		AtomicReference<Location> targetEye = new AtomicReference<>(eyeAt(10, 0));
		assertTrue(controller.tryFire(liveTarget(targetEye)));
		Vector offset = new Location(null, 0, 0, 0, -80f, 0f).getDirection().subtract(new Vector(1, 0, 0));

		// The target strafes 4 blocks sideways (and a little down) between rounds.
		targetEye.set(new Location(null, 10, 0.6, 4));
		boolean more = controller.burstTick(gun);

		Vector   newIdeal = new Vector(10, -1, 4).normalize();
		Location expected = new Location(null, 0, 0, 0).setDirection(newIdeal.clone().add(offset).normalize());
		ArgumentCaptor<Float> yaw   = ArgumentCaptor.forClass(Float.class);
		ArgumentCaptor<Float> pitch = ArgumentCaptor.forClass(Float.class);
		verify(shooter).setRotation(yaw.capture(), pitch.capture());
		assertEquals(expected.getYaw(), yaw.getValue(), 1e-3, "the round tracks the moved target");
		assertEquals(expected.getPitch(), pitch.getValue(), 1e-3);
		// Keystone's aim error is an additive world-frame vector, so re-adding it keeps the miss at about 10 degrees.
		double missDegrees = Math.toDegrees(
				new Location(null, 0, 0, 0, yaw.getValue(), pitch.getValue()).getDirection().angle(newIdeal));
		assertEquals(10, missDegrees, 1.5, "the aim error is kept, neither corrected nor grown");
		assertEquals(1, controller.fireRoundCalls);
		assertTrue(more);
	}

	@Test
	void burstTick_targetDead_endsTheBurstWithoutFiring() {
		LivingEntity shooter = mock(LivingEntity.class);
		when(shooter.isValid()).thenReturn(true);
		stubFacing(shooter, -90f);
		GunWeapon           gun        = mockGun(3, 16);
		RecordingController controller = newController(shooter, gun);
		LivingEntity        target     = liveTarget(new AtomicReference<>(eyeAt(10, 0)));
		assertTrue(controller.tryFire(target));

		when(target.isDead()).thenReturn(true);
		when(target.isValid()).thenReturn(false);
		boolean more = controller.burstTick(gun);

		assertFalse(more);
		verify(shooter, never()).setRotation(anyFloat(), anyFloat());
		assertEquals(0, controller.fireRoundCalls, "no round at a dead target");
	}

	// ── 0.6.0: live shooter (Citizens swaps the NPC's entity after spawn) ─────────────────────────────────────

	@Test
	void supplierShooter_burstRoundFacesTheCurrentEntity_notTheOneBoundAtCreation() {
		// Citizens replaced the entity ~2 s after spawn; rounds kept leaving from the removed one (squad-tactics).
		LivingEntity first = liveShooterAt(-90f);
		LivingEntity second = liveShooterAt(-90f);
		AtomicReference<LivingEntity> current = new AtomicReference<>(first);
		GunWeapon           gun        = mockGun(3, 16);
		RecordingController controller = newController(current::get, gun);
		assertTrue(controller.tryFire(liveTarget(new AtomicReference<>(eyeAt(10, 0)))));

		when(first.isValid()).thenReturn(false);
		current.set(second);
		boolean more = controller.burstTick(gun);

		assertTrue(more);
		verify(second).setRotation(anyFloat(), anyFloat());
		verify(first, never()).setRotation(anyFloat(), anyFloat());
		assertEquals(1, controller.fireRoundCalls, "the replacement entity keeps firing the burst");
	}

	@Test
	void supplierShooter_nullOrDeadOrInvalid_skipsFiringWithoutThrowing() {
		AtomicReference<LivingEntity> current = new AtomicReference<>();
		GunWeapon           gun        = mockGun(1, 6);
		RecordingController controller = newController(current::get, gun);
		LivingEntity        target     = liveTarget(new AtomicReference<>(eyeAt(10, 0)));

		assertFalse(controller.tryFire(target), "no entity yet: skip");
		assertTrue(controller.isShooterGone());

		LivingEntity dead = liveShooterAt(-90f);
		when(dead.isDead()).thenReturn(true);
		current.set(dead);
		assertFalse(controller.tryFire(target), "dead entity: skip");

		LivingEntity removed = liveShooterAt(-90f);
		when(removed.isValid()).thenReturn(false);
		current.set(removed);
		assertFalse(controller.tryFire(target), "removed entity: skip");
		controller.refreshHeldItem();

		assertEquals(0, controller.fireRoundCalls);
		assertFalse(controller.isBusy(), "a skipped trigger must not start a cooldown");
		verify(gun, never()).reload(any(), any(), anyBoolean());

		current.set(liveShooterAt(-90f));
		assertTrue(controller.tryFire(target), "fires again once a live entity is back");
		assertEquals(1, controller.fireRoundCalls);
	}

	@Test
	void supplierShooter_refreshHeldItemUsesTheCurrentEntity() {
		LivingEntity first = liveShooterAt(-90f);
		LivingEntity second = liveShooterAt(-90f);
		AtomicReference<LivingEntity> current = new AtomicReference<>(first);
		RecordingController controller = newController(current::get, mockGun(1, 6));

		current.set(second);
		controller.refreshHeldItem();

		verify(second).getEquipment();
		verify(first, never()).getEquipment();
	}

	@Test
	void factory_supplierOverload_bindsTheLiveShooter() {
		WeaponManager weapons = mock(WeaponManager.class);
		GunWeapon     gun     = mockGun(1, 6);
		when(weapons.createTransientWeapon("rifle")).thenReturn(gun);
		AtomicReference<LivingEntity> current = new AtomicReference<>();

		NpcWeaponControllerImpl controller = (NpcWeaponControllerImpl) new NpcWeaponFactoryImpl(
				null, weapons, mock(EffectRunner.class)).create(current::get, "rifle", 1.0, 0.0);

		assertTrue(controller.isShooterGone());
		current.set(liveShooterAt(-90f));
		assertFalse(controller.isShooterGone(), "the controller reads the supplier, not a snapshot");
	}

	// ---------------------------------------------------------------------------------------------------------------

	private static LivingEntity liveShooterAt(float yaw) {
		LivingEntity shooter = mock(LivingEntity.class);
		when(shooter.isValid()).thenReturn(true);
		stubFacing(shooter, yaw);
		return shooter;
	}

	private static RecordingController newController(Supplier<LivingEntity> shooter, GunWeapon gun) {
		return new RecordingController(mock(JavaPlugin.class), shooter, gun, NO_RATE_SCALING, 15.0,
		                               mock(EffectRunner.class));
	}

	private static RecordingController newController(GunWeapon gun, double fireRateMultiplier) {
		JavaPlugin   plugin  = mock(JavaPlugin.class);
		LivingEntity shooter = mock(LivingEntity.class);
		when(shooter.isValid()).thenReturn(true);
		// aimErrorDegrees is accepted and stored but must never affect this path (bartizan.md §1.6(8)) — a
		// deliberately nonzero, never-asserted-on value here would catch anyone who wires it in by mistake.
		return new RecordingController(plugin, shooter, gun, fireRateMultiplier, 15.0, mock(EffectRunner.class));
	}

	private static RecordingController newController(LivingEntity shooter, GunWeapon gun) {
		return new RecordingController(mock(JavaPlugin.class), shooter, gun, NO_RATE_SCALING, 15.0,
		                               mock(EffectRunner.class));
	}

	/** The shooter stands at the origin, eyes at y 1.6, facing {@code yaw} level; fresh Locations per call. */
	private static void stubFacing(LivingEntity shooter, float yaw) {
		when(shooter.getLocation()).thenAnswer(inv -> new Location(null, 0, 0, 0, yaw, 0f));
		when(shooter.getEyeLocation()).thenAnswer(inv -> new Location(null, 0, 1.6, 0, yaw, 0f));
	}

	/** An eye location level with the shooter's. */
	private static Location eyeAt(double x, double z) {
		return new Location(null, x, 1.6, z);
	}

	private static LivingEntity liveTarget(AtomicReference<Location> eye) {
		LivingEntity target = mock(LivingEntity.class);
		when(target.isValid()).thenReturn(true);
		when(target.getEyeLocation()).thenAnswer(inv -> eye.get().clone());
		return target;
	}

	/** A gun with 600 rounds a minute and this {@code Npc} block. */
	private static GunWeapon mockGun(int rounds, int pause) {
		GunWeapon gun = mock(GunWeapon.class);

		when(gun.getUuid()).thenReturn(UUID.randomUUID());
		when(gun.getCurrentSelectiveFire()).thenReturn(SelectiveFire.AUTO);
		when(gun.getNpcTrigger()).thenReturn(new GunWeapon.NpcTrigger(rounds, pause));
		when(gun.getStats()).thenReturn(GunStats.of(Map.of(GunStat.FIRE_RATE, 600.0)));

		return gun;
	}

	/** Takes ticks off until the controller may fire again, and lets the server tick along. */
	private static int busyTicks(RecordingController controller) {
		int ticks = 0;
		while (controller.isBusy()) {
			controller.tick();
			ServerTick.advance(1);
			ticks++;
		}
		return ticks;
	}

	private static int pauseOf(int pause, double fireRateMultiplier) {
		RecordingController controller = newController(mockGun(1, pause), fireRateMultiplier);
		assertTrue(controller.tryFire(mock(LivingEntity.class)));
		return busyTicks(controller);
	}

	/** A controller whose trigger was just pulled at a target straight ahead. */
	private static RecordingController burst(GunWeapon gun, LivingEntity shooter) {
		RecordingController controller = newController(shooter, gun);
		assertTrue(controller.tryFire(liveTarget(new AtomicReference<>(eyeAt(10, 0)))));
		return controller;
	}

	/**
	 * Test double: overrides the two Bukkit-touching hooks so the cadence arithmetic in
	 * {@link NpcWeaponControllerImpl} can be exercised with no live Bukkit server and no real timer.
	 */
	private static final class RecordingController extends NpcWeaponControllerImpl {

		int fireRoundCalls;
		int scheduleBurstCalls;
		int lastBurstRounds = -1;

		RecordingController(JavaPlugin plugin, LivingEntity shooter, GunWeapon weapon, double fireRateMultiplier,
		                    double aimErrorDegrees, EffectRunner effectRunner) {
			super(plugin, shooter, weapon, fireRateMultiplier, aimErrorDegrees, effectRunner);
		}

		RecordingController(JavaPlugin plugin, Supplier<LivingEntity> shooter, GunWeapon weapon,
		                    double fireRateMultiplier, double aimErrorDegrees, EffectRunner effectRunner) {
			super(plugin, shooter, weapon, fireRateMultiplier, aimErrorDegrees, effectRunner);
		}

		@Override
		boolean fireRound(GunWeapon gun) {
			fireRoundCalls++;
			return true;
		}

		@Override
		void scheduleBurst(GunWeapon gun, int rounds) {
			burstRounds = rounds;
			scheduleBurstCalls++;
			lastBurstRounds = rounds;
		}
	}

}
