package org.luckyraven.bartizan.api.weapon.stats;

import org.luckyraven.bartizan.api.weapon.stats.StatChange.Op;

import java.util.Collection;
import java.util.Map;

/**
 * All numbers of one gun, and the one place that works them out: {@code limit(base x times + plus)}. First every
 * {@link Op#SET}, then every {@link Op#MULTIPLY}, then every {@link Op#ADD}, over all layers together, so the order in
 * which attachments and plugins add their changes never matters. Never changes after it is made.
 */
public final class GunStats {

	private static final GunStat[] ALL = GunStat.values();

	private final double[] base;
	private final double[] times;
	private final double[] plus;

	private GunStats(double[] base, double[] times, double[] plus) {
		this.base  = base;
		this.times = times;
		this.plus  = plus;
	}

	/** The numbers of a gun file. A number that is missing counts as 0, {@link GunStat#SPREAD} as 1. */
	public static GunStats of(Map<GunStat, Double> base) {
		double[] numbers = new double[ALL.length];
		double[] times   = new double[ALL.length];
		for (GunStat stat : ALL) {
			numbers[stat.ordinal()] = base.getOrDefault(stat, stat == GunStat.SPREAD ? 1.0 : 0.0);
			times[stat.ordinal()]   = 1.0;
		}
		return new GunStats(numbers, times, new double[ALL.length]);
	}

	public double get(GunStat stat) {
		int i = stat.ordinal();
		return stat.limit(base[i] * times[i] + plus[i]);
	}

	/** These numbers with more changes on top. */
	public GunStats with(Collection<StatChange> changes) {
		if (changes.isEmpty()) return this;

		GunStats copy = new GunStats(base.clone(), times.clone(), plus.clone());
		for (StatChange change : changes) {
			int i = change.stat().ordinal();
			switch (change.op()) {
				case SET -> copy.base[i] = change.value();
				case MULTIPLY -> copy.times[i] *= change.value();
				case ADD -> copy.plus[i] += change.value();
			}
		}
		return copy;
	}

	/** Server ticks from one shot to the next, with decimals: 700 rounds a minute is one round every 1.714 ticks. */
	public double ticksPerShot() {
		return 1200.0 / get(GunStat.FIRE_RATE);
	}

	@Override
	public String toString() {
		StringBuilder text = new StringBuilder("GunStats{");
		for (GunStat stat : ALL) text.append(stat.ordinal() == 0 ? "" : ",").append(stat).append('=').append(get(stat));
		return text.append('}').toString();
	}

}
