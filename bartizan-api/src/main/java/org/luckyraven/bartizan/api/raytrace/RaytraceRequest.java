package org.luckyraven.bartizan.api.raytrace;

import lombok.Getter;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Immutable description of a single weapon raytrace. Built by a weapon action and submitted to
 * {@link WeaponRaytracer#fireInstant} (for hitscan) or driven through {@link WeaponRaytracer#advanceSegment} per tick
 * (for stepped slow projectiles).
 * <p>
 * For weapons that want the standard damage pipeline (rifles, melee), leave {@link #impactHandler} null. For weapons
 * with non-standard semantics (incendiary fire ticks, biological potion effects), supply a custom handler — it is
 * invoked on every uncancelled impact instead of the default damage application.
 */
@Getter
public class RaytraceRequest {

	private final LivingEntity                        shooter;
	private final Weapon                              weapon;
	private final Location                            origin;
	private final Vector                              direction;
	private final double                              maxDistance;
	private final double                              baseDamage;
	private final double                              hitboxExpansion;
	private final int                                 maxIterations;
	private final Predicate<Entity>                   entityFilter;
	private final Consumer<WeaponRaytraceImpactEvent> impactHandler;
	private final double                              gravity;
	private final double                              projectileSpeed;
	/**
	 * Whether {@code WeaponRaytracerImpl.playFlybySounds} should run for this request. Defaults to {@code true};
	 * a multi-pellet shot (shotgun spread) sets this {@code false} on every pellet but the first so a bystander
	 * hears the fly-by sound once per shot, not once per pellet.
	 */
	private final boolean                             playFlyby;
	/** The numbers of the gun for this one shot. {@code null} for a weapon that is no gun. */
	@Nullable
	private final GunStats                            stats;

	private RaytraceRequest(Builder b) {
		this.shooter         = b.shooter;
		this.weapon          = b.weapon;
		this.origin          = b.origin;
		this.direction       = b.direction;
		this.maxDistance     = b.maxDistance;
		this.baseDamage      = b.baseDamage;
		this.hitboxExpansion = b.hitboxExpansion;
		this.maxIterations   = b.maxIterations;
		this.entityFilter    = b.entityFilter;
		this.impactHandler   = b.impactHandler;
		this.gravity         = b.gravity;
		this.projectileSpeed = b.projectileSpeed;
		this.playFlyby       = b.playFlyby;
		this.stats           = b.stats == null && b.weapon instanceof GunWeapon gun ? gun.getStats() : b.stats;
	}

	public static Builder builder() {
		return new Builder();
	}

	public static class Builder {

		private LivingEntity                        shooter;
		private Weapon                              weapon;
		private Location                            origin;
		private Vector                              direction;
		private double                              maxDistance     = 64.0;
		private double                              baseDamage;
		private double                              hitboxExpansion = 0.3;
		private int                                 maxIterations   = 8;
		private Predicate<Entity>                   entityFilter    = e -> true;
		private Consumer<WeaponRaytraceImpactEvent> impactHandler;
		private double                              gravity         = 0.0;
		private double                              projectileSpeed = 1.0;
		private boolean                             playFlyby       = true;
		private GunStats                            stats;

		public Builder shooter(LivingEntity shooter) {
			this.shooter = shooter;
			return this;
		}

		public Builder weapon(Weapon weapon) {
			this.weapon = weapon;
			return this;
		}

		public Builder origin(Location origin) {
			this.origin = origin;
			return this;
		}

		public Builder direction(Vector direction) {
			this.direction = direction;
			return this;
		}

		public Builder maxDistance(double maxDistance) {
			this.maxDistance = maxDistance;
			return this;
		}

		public Builder baseDamage(double baseDamage) {
			this.baseDamage = baseDamage;
			return this;
		}

		public Builder hitboxExpansion(double hitboxExpansion) {
			this.hitboxExpansion = hitboxExpansion;
			return this;
		}

		public Builder maxIterations(int maxIterations) {
			this.maxIterations = maxIterations;
			return this;
		}

		public Builder entityFilter(Predicate<Entity> entityFilter) {
			this.entityFilter = entityFilter;
			return this;
		}

		public Builder impactHandler(@Nullable Consumer<WeaponRaytraceImpactEvent> impactHandler) {
			this.impactHandler = impactHandler;
			return this;
		}

		public Builder gravity(double gravity) {
			this.gravity = gravity;
			return this;
		}

		public Builder projectileSpeed(double projectileSpeed) {
			this.projectileSpeed = projectileSpeed;
			return this;
		}

		public Builder playFlyby(boolean playFlyby) {
			this.playFlyby = playFlyby;
			return this;
		}

		/** Only for a shot with other numbers than its gun has; without it those of the gun count. */
		public Builder stats(GunStats stats) {
			this.stats = stats;
			return this;
		}

		public RaytraceRequest build() {
			if (shooter == null || weapon == null || origin == null || direction == null) {
				throw new IllegalStateException("RaytraceRequest requires shooter, weapon, origin, and direction");
			}
			return new RaytraceRequest(this);
		}

	}

}
