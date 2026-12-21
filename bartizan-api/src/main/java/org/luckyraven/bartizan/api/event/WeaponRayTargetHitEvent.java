package org.luckyraven.bartizan.api.event;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.luckyraven.bartizan.api.raytrace.RayTarget;
import org.luckyraven.bartizan.api.raytrace.RayTargetProvider;
import org.luckyraven.bartizan.api.weapon.Weapon;

/**
 * A bullet ended on a {@link RayTargetProvider}'s target. Cancelling is for listeners; the bullet has stopped either
 * way. Fired instead of {@link WeaponRaytraceImpactEvent} for that hit, and no {@code impactHandler} runs for it.
 */
public class WeaponRayTargetHitEvent extends WeaponEvent implements Cancellable {

	private static final HandlerList handler = new HandlerList();

	private final LivingEntity shooter;
	private final RayTarget    target;
	private final Location     impactPoint;
	private final double       damage;

	private boolean cancelled;

	public WeaponRayTargetHitEvent(Weapon weapon, LivingEntity shooter, RayTarget target, Location impactPoint,
	                               double damage) {
		super(weapon);
		this.shooter     = shooter;
		this.target      = target;
		this.impactPoint = impactPoint.clone();
		this.damage      = damage;
	}

	public static HandlerList getHandlerList() {
		return handler;
	}

	public LivingEntity getShooter() {
		return shooter;
	}

	public RayTarget getTarget() {
		return target;
	}

	/**
	 * @return a copy of the point where the bullet stopped
	 */
	public Location getImpactPoint() {
		return impactPoint.clone();
	}

	/**
	 * The bullet's damage at this point: its current damage plus, for a gun, the {@code Damage.Dropoff} for the
	 * straight distance from the shot's origin to the impact point (the drop a living target there would get), then
	 * the weapon's flat damage, floored at zero. Armour, wearables, critical hits and hit zones do not apply. A weapon
	 * that is not a gun (a rocket) has no drop.
	 *
	 * @return the bullet's damage at this point, never negative
	 */
	public double getDamage() {
		return damage;
	}

	@Override
	public boolean isCancelled() {
		return cancelled;
	}

	@Override
	public void setCancelled(boolean cancel) {
		this.cancelled = cancel;
	}

	@Override
	public @NotNull HandlerList getHandlers() {
		return handler;
	}

}
