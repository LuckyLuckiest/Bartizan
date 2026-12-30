package org.luckyraven.bartizan.api.weapon.stats;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.weapon.BodyZone;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;
import org.luckyraven.bartizan.api.weapon.stats.StatChange.Op;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** The one calculation behind every number of a gun, and what a bullet does at a distance and in a part of the body. */
@DisplayName("GunStats and GunDamage")
class GunStatsTest {

	private static final GunStats RIFLE = GunStats.of(Map.of(GunStat.DAMAGE, 3.0, GunStat.RANGE, 80.0, GunStat.HEAD, 1.5,
	                                                         GunStat.FIRE_RATE, 700.0));

	@Test
	@DisplayName("first set, then multiply, then add, whatever the order of the changes is")
	void order_doesNotMatter() {
		StatChange set      = new StatChange(GunStat.DAMAGE, Op.SET, 10);
		StatChange multiply = new StatChange(GunStat.DAMAGE, Op.MULTIPLY, 1.5);
		StatChange add      = new StatChange(GunStat.DAMAGE, Op.ADD, 2);

		assertEquals(17, RIFLE.with(List.of(set, multiply, add)).get(GunStat.DAMAGE), 1e-9);
		assertEquals(17, RIFLE.with(List.of(add, multiply, set)).get(GunStat.DAMAGE), 1e-9);
		assertEquals(17, RIFLE.with(List.of(add)).with(List.of(set)).with(List.of(multiply)).get(GunStat.DAMAGE), 1e-9);
		assertEquals(3, RIFLE.get(GunStat.DAMAGE), 1e-9, "the numbers of the file never change");
	}

	@Test
	@DisplayName("a number stays inside its limits")
	void limits() {
		assertEquals(1200, RIFLE.with(List.of(new StatChange(GunStat.FIRE_RATE, Op.MULTIPLY, 9))).get(GunStat.FIRE_RATE));
		assertEquals(0, RIFLE.with(List.of(new StatChange(GunStat.DAMAGE, Op.ADD, -50))).get(GunStat.DAMAGE));
	}

	@Test
	@DisplayName("a missing number is 0, the spread factor is 1, no changes give the same object")
	void missing() {
		assertEquals(0, RIFLE.get(GunStat.ZOOM));
		assertEquals(1, RIFLE.get(GunStat.SPREAD));
		assertSame(RIFLE, RIFLE.with(List.of()));
	}

	@Test
	@DisplayName("700 rounds a minute are one round every 1.714 server ticks")
	void ticksPerShot() {
		assertEquals(1.714, RIFLE.ticksPerShot(), 0.001);
	}

	@Test
	@DisplayName("full damage up to 40 %, then a straight line down to 60 % at the end of the range")
	void distance() {
		DamageData data = new DamageData();
		data.setFullShare(0.4);
		data.setFarShare(0.6);

		assertEquals(1.0, GunDamage.distanceFactor(RIFLE, data, 0), 1e-9);
		assertEquals(1.0, GunDamage.distanceFactor(RIFLE, data, 32), 1e-9);
		assertEquals(0.8, GunDamage.distanceFactor(RIFLE, data, 56), 1e-9);
		assertEquals(0.6, GunDamage.distanceFactor(RIFLE, data, 80), 1e-9);
		assertEquals(0.6, GunDamage.distanceFactor(RIFLE, data, 500), 1e-9);
	}

	@Test
	@DisplayName("without the two shares the damage is the same everywhere")
	void distance_flat() {
		assertEquals(1.0, GunDamage.distanceFactor(RIFLE, new DamageData(), 79), 1e-9);
	}

	@Test
	@DisplayName("head and legs multiply, body and arms take the plain damage")
	void zones() {
		DamageData data = new DamageData();
		data.setLegs(0.8);

		assertEquals(1.5, GunDamage.zoneFactor(RIFLE, data, BodyZone.HEAD));
		assertEquals(1.0, GunDamage.zoneFactor(RIFLE, data, BodyZone.BODY));
		assertEquals(1.0, GunDamage.zoneFactor(RIFLE, data, BodyZone.ARMS));
		assertEquals(0.8, GunDamage.zoneFactor(RIFLE, data, BodyZone.LEGS));
		assertEquals(0.8, GunDamage.zoneFactor(RIFLE, data, BodyZone.FEET));
	}

}
