package org.luckyraven.bartizan.raytrace;

import com.cryptomorin.xseries.particles.XParticle;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

/**
 * Draws a blast and a smoke cloud as wide as they really are (BZ-RT-27, BZ-FA-28). Sent with the long-distance flag:
 * without it nobody further than 32 blocks away sees anything.
 */
public final class AreaVisuals {

	/** The emitter alone is about 8 blocks wide, too much for a small blast. */
	private static final double EMITTER_FROM_RADIUS = 3.0;
	/** The largest dust there is. Unlike a campfire puff it stays opaque until it is gone. */
	private static final Particle.DustOptions SMOKE_DUST = new Particle.DustOptions(Color.fromRGB(158, 153, 148), 4F);

	private AreaVisuals() {
	}

	/** Fireball, sparks, dark smoke, and grey smoke that stays for some seconds. */
	public static void blast(Location centre, double radius) {
		if (radius >= EMITTER_FROM_RADIUS) {
			spawn(XParticle.EXPLOSION_EMITTER, centre, 1, 0, 0);
		}
		spawn(XParticle.EXPLOSION, centre, amount(radius, 3), radius * 0.35, 0);
		spawn(XParticle.FLAME, centre, amount(radius, 20), radius * 0.25, 0.12);
		spawn(XParticle.LAVA, centre, amount(radius, 3), radius * 0.2, 0);
		spawn(XParticle.LARGE_SMOKE, centre, amount(radius, 15), radius * 0.35, 0.05);
		spawn(XParticle.CAMPFIRE_COSY_SMOKE, centre, amount(radius, 8), radius * 0.35, 0.01);
	}

	/**
	 * {@code steps} ticks of a smoke cloud. A puff lives about 4 seconds and hardly rises, so some for every tick fill
	 * the whole ball and keep it full. The puffs give the shape but fade early; the dust is what hides people.
	 */
	public static void smoke(Location centre, double radius, int steps) {
		Location middle = centre.clone().add(0, radius * 0.4, 0);
		spawn(XParticle.CAMPFIRE_COSY_SMOKE, middle, amount(radius, 6) * steps, radius * 0.45, 0);
		spawn(XParticle.DUST, middle, amount(radius, 12) * steps, radius * 0.45, 0, SMOKE_DUST);
	}

	/** Pieces of a broken block flying out of a blast. */
	public static void debris(Location at, BlockData block) {
		World    world    = at.getWorld();
		Particle particle = XParticle.BLOCK.get();
		if (world == null || particle == null) return;

		world.spawnParticle(particle, at, 12, 0.4, 0.4, 0.4, 0.2, block, true);
	}

	private static int amount(double radius, int perBlock) {
		return Math.max(1, (int) Math.round(radius * perBlock));
	}

	private static void spawn(XParticle type, Location at, int count, double spread, double speed) {
		spawn(type, at, count, spread, speed, null);
	}

	private static void spawn(XParticle type, Location at, int count, double spread, double speed,
	                          Particle.DustOptions dust) {
		World    world    = at.getWorld();
		Particle particle = type.get();
		if (world == null || particle == null) return;

		world.spawnParticle(particle, at, count, spread, spread * 0.8, spread, speed, dust, true);
	}

}
