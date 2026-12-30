package org.luckyraven.bartizan.api.weapon.stats;

import lombok.Getter;

/**
 * One number of a gun. The name is the key of the gun file ({@code Stats.Fire_Rate}), and the unit is the unit of the
 * file: seconds, degrees, blocks, rounds a minute.
 */
@Getter
public enum GunStat {

	/** Damage of one bullet or pellet in the body, up close. */
	DAMAGE("Damage", 0, 1000),
	/** Blocks until the bullet ends. */
	RANGE("Range", 1, 300),
	/** Damage times this in the head. */
	HEAD("Head", 0, 20),
	/** 0 = armour protects fully, 1 = armour does nothing. */
	ARMOR_PIERCING("Armor_Piercing", 0, 1),
	/** Rounds a minute. 1200 is one round every server tick. */
	FIRE_RATE("Fire_Rate", 1, 1200),
	/** Rounds in a full magazine. */
	MAGAZINE("Magazine", 1, 10000),
	/** Seconds; for one round when the gun loads round by round. */
	RELOAD_TIME("Reload_Time", 0, 120),
	/** Seconds to raise the gun: after drawing it, and until it aims exactly. */
	AIM_TIME("Aim_Time", 0, 10),
	/** 0 = no zoom. */
	ZOOM("Zoom", 0, 5),
	/** Percent of the normal walking speed. */
	MOVE_SPEED("Move_Speed", 10, 200),
	/** Factor on the whole spread. Not in the gun file, it starts at 1. */
	SPREAD("Spread", 0, 10),
	/** Degrees the view goes up with every shot ({@code Stats.Recoil.Up}). */
	RECOIL("Recoil", 0, 45);

	private final String key;
	private final double lowest;
	private final double highest;

	GunStat(String key, double lowest, double highest) {
		this.key     = key;
		this.lowest  = lowest;
		this.highest = highest;
	}

	double limit(double value) {
		return Math.max(lowest, Math.min(highest, value));
	}

}
