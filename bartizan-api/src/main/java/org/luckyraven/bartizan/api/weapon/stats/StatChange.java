package org.luckyraven.bartizan.api.weapon.stats;

/** One change of one number of a gun, by an attachment, an ammunition type or another plugin. */
public record StatChange(GunStat stat, Op op, double value) {

	public enum Op {
		SET,
		MULTIPLY,
		ADD
	}

}
