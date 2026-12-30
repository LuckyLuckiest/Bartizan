package org.luckyraven.bartizan.api.weapon.stats;

import org.luckyraven.bartizan.api.weapon.BodyZone;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;

/** What one bullet does at a distance and in a part of the body, before armour. */
public final class GunDamage {

	private GunDamage() {
	}

	/**
	 * The part of the full damage that is left at this distance: all of it up to {@code Full_Damage_To}, the share of
	 * {@code Damage_Far} at the end of the range, a straight line between them.
	 */
	public static double distanceFactor(GunStats stats, DamageData data, double distance) {
		double range = stats.get(GunStat.RANGE);
		double full  = range * data.getFullShare();
		if (distance <= full || full >= range) return 1.0;

		double way = Math.min(1.0, (distance - full) / (range - full));
		return 1.0 + (data.getFarShare() - 1.0) * way;
	}

	public static double zoneFactor(GunStats stats, DamageData data, BodyZone zone) {
		return switch (zone) {
			case HEAD -> stats.get(GunStat.HEAD);
			case LEGS, FEET -> data.getLegs();
			case BODY, ARMS -> 1.0;
		};
	}

}
