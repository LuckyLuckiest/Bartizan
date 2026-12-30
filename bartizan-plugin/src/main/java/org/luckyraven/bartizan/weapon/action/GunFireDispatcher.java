package org.luckyraven.bartizan.weapon.action;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.bartizan.util.ServerTick;
import org.luckyraven.keystone.timer.CountdownTimer;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.keystone.timer.Timer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The SINGLE/BURST shot (and burst-sequence) dispatch, extracted out of {@code WeaponInteract} so
 * {@code WeaponSelectiveFireChangeListener}'s scoped {@code F} fire (weapons-roadmap.md gate {@code HP}) fires
 * through the exact same path a trigger click uses, instead of a second copy of it. AUTO is not handled here -
 * both callers construct their own {@link FullAutoTask}, since each owns a different lifecycle for it (a held
 * right-click trigger vs. the spyglass's own vanilla use).
 */
public final class GunFireDispatcher {

	private static final long MILLIS_PER_TICK = 50L;

	/**
	 * The fire clock of every gun: the server tick of its next shot, with decimals, so 700 rounds a minute really are
	 * 700 (BZ-CF-21). It belongs to the gun, not to the hand: another slot and back does not clear it (BZ-FA-16).
	 */
	private static final Map<UUID, Double> nextShot = new ConcurrentHashMap<>();

	/** Weapons that must wait for a whole number of ticks: thrown ones, the flamethrower, and a refused press. */
	private static final Map<UUID, Long> pressLockUntilMillis = new ConcurrentHashMap<>();

	/**
	 * Weapons with a pending {@code Weapon_Consumed.Time} countdown (BZ-EV-06): the first shot starts it, later shots
	 * while it runs don't stack another one. The countdown drops its own entry when it ends. Removal is held-only:
	 * the end callback removes the weapon only if it is still in a hand ({@code replaceHeldWeapon}); a weapon moved
	 * out of both hands by then is kept, and its next shot starts a fresh countdown.
	 */
	private static final Set<UUID> consumeCountdowns = ConcurrentHashMap.newKeySet();

	private static final int EMPTY_CLICK_TICKS = 4;

	private GunFireDispatcher() {
	}

	/**
	 * @return {@code true} while {@code weaponUuid}'s fire-rate window (set by the last {@link #lock} call) hasn't
	 * 		elapsed yet.
	 */
	public static boolean isLocked(UUID weaponUuid) {
		Long lockedUntil = pressLockUntilMillis.get(weaponUuid);
		return lockedUntil != null && System.currentTimeMillis() < lockedUntil;
	}

	/**
	 * Records {@code weaponUuid}'s fire-rate deadline, {@code lockTicks} ticks from now, and drops every lapsed
	 * deadline (BZ-FA-12): nothing else removes an entry, so a weapon consumed, destroyed or taken off a quitting
	 * player would keep its own for the life of the JVM. A lapsed entry gates nothing, so the map holds only weapons
	 * fired within their last fire-rate window.
	 */
	public static void lock(UUID weaponUuid, long lockTicks) {
		long now = System.currentTimeMillis();
		pressLockUntilMillis.values().removeIf(lockedUntil -> lockedUntil <= now);
		pressLockUntilMillis.put(weaponUuid, now + lockTicks * MILLIS_PER_TICK);
	}

	/**
	 * Clears {@code weaponUuid}'s fire-rate deadline. Not for a weapon swap, which must not shorten the wait
	 * (BZ-FA-16): only the tests use it, to skip the wait.
	 */
	public static void unlock(UUID weaponUuid) {
		nextShot.remove(weaponUuid);
		pressLockUntilMillis.remove(weaponUuid);
	}

	/**
	 * Asks the fire clock for one pull of the trigger, and books it when the answer is yes. A burst books all its rounds
	 * and a wait of two more shots.
	 *
	 * @param early ticks a pull may come too soon. 1 for a click, so that lag does not swallow it: the clock keeps the
	 * 		debt, so nobody shoots faster than the gun.
	 */
	public static boolean tryFire(GunWeapon weapon, int early) {
		if (weapon.isShootLocked()) return false;
		if (weapon.isMagazineEmpty() || weapon.isBroken()) {
			// nothing leaves the gun, so there is no shot to wait for: only the empty click must not come every tick
			if (isLocked(weapon.getUuid())) return false;
			lock(weapon.getUuid(), EMPTY_CLICK_TICKS);
			return true;
		}

		int rounds = weapon.roundsPerPull();
		return tryFire(weapon.getUuid(), ServerTick.now(), weapon.getStats().ticksPerShot() * (rounds > 1 ? rounds + 2 : 1),
		               early);
	}

	/** Whether {@link #tryFire} would let a click shoot now. Books nothing. */
	public static boolean isReady(GunWeapon weapon) {
		return !weapon.isShootLocked() && !weapon.isMagazineEmpty() &&
		       ServerTick.now() + 1 >= nextShot.getOrDefault(weapon.getUuid(), 0.0);
	}

	/** The same for one single round, whatever the mode is: computer players count their own rounds. */
	public static boolean tryFireRound(GunWeapon weapon) {
		return tryFire(weapon.getUuid(), ServerTick.now(), weapon.getStats().ticksPerShot(), 0);
	}

	static boolean tryFire(UUID weaponUuid, long tick, double cost, int early) {
		double next = nextShot.getOrDefault(weaponUuid, 0.0);
		if (tick + early < next) return false;

		// a gun that waited longer than it had to starts fresh, else it keeps the part of a tick it is late by
		nextShot.values().removeIf(due -> tick - due >= 1);
		nextShot.put(weaponUuid, (tick - next < 1 ? next : tick) + cost);
		return true;
	}

	/** One pull of the trigger, after {@link #tryFire} said yes: a round, and in burst mode the ones that follow. */
	public static void shoot(JavaPlugin plugin, WeaponService weaponService, GunWeapon weapon,
	                         WeaponRaytracer raytracer, EffectRunner effectRunner, Player player) {
		int rounds = weapon.roundsPerPull();

		shootInterval(plugin, weaponService, weapon, raytracer, effectRunner, player);
		if (rounds <= 1) return;

		double ticksPerShot = weapon.getStats().ticksPerShot();
		new Timer(plugin, 1L, 1L) {
			private int fired = 1;
			private int ticks;

			@Override
			public void run() {
				if (++ticks < fired * ticksPerShot) return;

				shootInterval(plugin, weaponService, weapon, raytracer, effectRunner, player);
				if (++fired >= rounds) stop();
			}
		}.start(false);
	}

	private static void shootInterval(JavaPlugin plugin, WeaponService weaponService, GunWeapon weapon,
	                                  WeaponRaytracer raytracer, EffectRunner effectRunner, Player player) {
		GunAction gunAction = new GunAction(plugin, weaponService, weapon, raytracer, effectRunner);

		gunAction.weaponShoot(player);

		if (weapon.getWeaponConsumedOnShot() > 0 &&
		    weapon.getCurrentMagCapacity() == weapon.getWeaponConsumedOnShot()) {
			weaponService.replaceHeldWeapon(player, weapon, null);
		}

		int consumeOnTime = weapon.getDurabilityData().getConsumeOnTime();
		if (consumeOnTime <= -1) return;

		UUID weaponUuid = weapon.getUuid();
		if (!consumeCountdowns.add(weaponUuid)) return;

		CountdownTimer timer = new CountdownTimer(plugin, 0L, 0L, consumeOnTime, null, null, time -> {
			consumeCountdowns.remove(weaponUuid);
			weaponService.replaceHeldWeapon(player, weapon, null);
		});

		timer.start(false);
	}

}
