package org.luckyraven.bartizan.api.weapon.spread;

import org.bukkit.util.Vector;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.SpreadData;

import java.util.Random;
import java.util.function.LongSupplier;

/** Where the bullets of one gun go: how wide the circle is right now, and a random point inside it. */
public class SpreadManager {

	private final Weapon       weapon;
	private final Random       random;
	private final LongSupplier clock;

	private double heat;
	private long   lastShotMillis;

	public SpreadManager(Weapon weapon) {
		this(weapon, new Random(), System::currentTimeMillis);
	}

	SpreadManager(Weapon weapon, Random random, LongSupplier clock) {
		this.weapon = weapon;
		this.random = random;
		this.clock  = clock;
	}

	/** What the shooter is doing at the moment of the shot. {@code aimed}: 0 from the hip, 1 aims exactly. */
	public record Stance(double aimed, boolean sneaking, boolean walking, boolean sprinting, boolean airborne) {

		/** Standing still, not aiming. Also every computer player: those have their own aim error. */
		public static final Stance STANDING = new Stance(0.0, false, false, false, false);

	}

	/**
	 * How many degrees off the crosshair the next bullet may go. Asked once for each shot, not for each pellet: it
	 * counts the shot, so the one after it is wider.
	 *
	 * @param factor the {@code SPREAD} number of the gun
	 * @param secondsPerShot the time between two shots at the full rate of the gun; only longer waits cool it down
	 */
	public double nextShot(Stance stance, double factor, double secondsPerShot) {
		SpreadData data = weapon.getSpreadData();
		if (data == null) return 0.0;

		double degrees = stance.sneaking() ? data.getSneaking() : data.getStanding();
		degrees += (data.getAiming() - degrees) * stance.aimed();

		if (stance.airborne()) degrees += data.getJumping();
		else if (stance.walking()) degrees += data.getWalking() * (stance.sprinting() ? 2 : 1);

		long   now  = clock.getAsLong();
		double idle = (now - lastShotMillis) / 1000.0 - secondsPerShot;
		// one tick of tolerance: a shot can only fall on a whole tick
		if (idle > 0.06) {
			heat = data.getRecovery() > 0 ? Math.max(0.0, heat - data.getMaximum() * idle / data.getRecovery()) : 0.0;
		}
		degrees += heat;

		heat           = Math.min(data.getMaximum(), heat + data.getPerShot());
		lastShotMillis = now;

		return Math.max(0.0, degrees * factor);
	}

	/** A random direction inside a circle this many degrees wide around the aim, more often near the middle. */
	public Vector spread(Vector aim, double degrees) {
		Vector direction = aim.clone().normalize();
		if (degrees <= 0) return direction;

		double off  = Math.toRadians(degrees * random.nextDouble());
		double turn = 2 * Math.PI * random.nextDouble();

		Vector side = Math.abs(direction.getY()) > 0.99 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
		Vector u    = direction.getCrossProduct(side).normalize();
		Vector v    = direction.getCrossProduct(u);

		return direction.multiply(Math.cos(off))
		                .add(u.multiply(Math.sin(off) * Math.cos(turn)))
		                .add(v.multiply(Math.sin(off) * Math.sin(turn)));
	}

}
