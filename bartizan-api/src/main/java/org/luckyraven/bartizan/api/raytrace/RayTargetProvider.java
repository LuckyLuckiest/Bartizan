package org.luckyraven.bartizan.api.raytrace;

import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

/**
 * Something that is not a Bukkit entity or block but can stop a bullet. Register it on Bukkit's ServicesManager.
 * <p>
 * Bartizan reads every registration at each step of every ray (instant shots, each shotgun pellet and each tick of a
 * stepped projectile), so a provider registered or unregistered at any time takes effect on the next step. The
 * nearest of entity, provider target and block wins; on a tie the entity wins, then the target, then the block. A
 * target hit fires {@link org.luckyraven.bartizan.api.event.WeaponRayTargetHitEvent} and ends the ray: penetration and
 * ricochet do not apply to it. A provider that throws is skipped for that step and logged once per provider class.
 */
@FunctionalInterface
public interface RayTargetProvider {

	/**
	 * Your nearest target on the stretch {@code origin + direction * max}, or null. {@code direction} has length 1.
	 * Called on the main thread; must not change the world. The request tells you the weapon and the shooter. The
	 * origin and direction are copies. A target farther than {@code max} is ignored.
	 */
	@Nullable
	RayTarget trace(RaytraceRequest request, Location origin, Vector direction, double max);

}
