package org.luckyraven.bartizan.api.weapon.spread;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.dto.SpreadData;
import org.luckyraven.bartizan.api.weapon.spread.SpreadManager.Stance;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The circle a bullet can land in: where it starts, what makes it wider, and how it cools down. */
@DisplayName("SpreadManager — the circle in degrees")
class SpreadManagerTest {

	/** Standing 3, sneaking 2, aiming 0.4, walking 1, jumping 6, each shot 0.25 up to 2, recovery 0.4 s. */
	private static final SpreadData RIFLE = new SpreadData(3, 2, 0.4, 1, 6, 0.25, 2, 0.4);

	private long          now = 1_000_000;
	private GunWeapon     weapon;
	private SpreadManager manager;

	@BeforeEach
	void setUp() {
		weapon = WeaponFixtures.gunWeapon(30, 1);
		weapon.setSpreadData(RIFLE.clone());
		manager = new SpreadManager(weapon, new Random(42), () -> now);
	}

	@Test
	@DisplayName("no spread in the file: the bullet goes exactly where the crosshair is")
	void noSpread_exact() {
		weapon.setSpreadData(null);

		assertEquals(0, next(Stance.STANDING));
		assertEquals(new Vector(1, 0, 0), manager.spread(new Vector(1, 0, 0), 0));
	}

	@Test
	@DisplayName("standing, sneaking, aiming, half raised")
	void stances() {
		assertEquals(3, first(Stance.STANDING), 1e-9);
		assertEquals(2, first(new Stance(0, true, false, false, false)), 1e-9);
		assertEquals(0.4, first(new Stance(1, false, false, false, false)), 1e-9);
		assertEquals(0.4, first(new Stance(1, true, false, false, false)), 1e-9);
		assertEquals(1.7, first(new Stance(0.5, false, false, false, false)), 1e-9, "a quick look is not exact yet");
	}

	@Test
	@DisplayName("walking, sprinting and jumping come on top; in the air only jumping counts")
	void movement() {
		assertEquals(4, first(new Stance(0, false, true, false, false)), 1e-9);
		assertEquals(5, first(new Stance(0, false, true, true, false)), 1e-9);
		assertEquals(9, first(new Stance(0, false, true, true, true)), 1e-9);
	}

	@Test
	@DisplayName("holding the trigger makes it wider up to the maximum, 0.4 s without a shot cools it down")
	void heat() {
		assertEquals(3.0, next(Stance.STANDING), 1e-9, "the first shot is as exact as the file says");
		for (int shot = 2; shot <= 9; shot++) {
			now += 100;
			assertEquals(3 + 0.25 * (shot - 1), next(Stance.STANDING), 1e-9);
		}
		now += 100;
		assertEquals(5.0, next(Stance.STANDING), 1e-9, "never more than Maximum on top");

		now += 300; // 100 ms of it is the normal time between two shots, 200 ms cool it down by half
		assertEquals(4.0, next(Stance.STANDING), 1e-9);
		now += 5000;
		assertEquals(3.0, next(Stance.STANDING), 1e-9);
	}

	@Test
	@DisplayName("a slow gun does not cool down between its own shots, and one tick more is no pause")
	void ownFireRate_isNoPause() {
		manager.nextShot(Stance.STANDING, 1, 1.0);
		now += 1050;

		assertEquals(3.25, manager.nextShot(Stance.STANDING, 1, 1.0), 1e-9);
	}

	@Test
	@DisplayName("the SPREAD number of the gun is a factor on everything")
	void factor() {
		assertEquals(4.5, manager.nextShot(Stance.STANDING, 1.5, 0.1), 1e-9);
	}

	@Test
	@DisplayName("every bullet stays inside the circle, in all directions, more often near the middle")
	void circle() {
		for (Vector aim : new Vector[]{new Vector(0, 0, 1), new Vector(0, 1, 0), new Vector(1, -3, 2)}) {
			int near = 0;
			for (int i = 0; i < 2000; i++) {
				Vector bullet = manager.spread(aim, 5);
				double off    = Math.toDegrees(bullet.angle(aim));
				assertEquals(1, bullet.length(), 1e-9);
				assertTrue(off <= 5.001, "off by " + off);
				if (off <= 2.5) near++;
			}
			assertTrue(near > 900 && near < 1100, "half of them in the inner half: " + near);
		}
	}

	private double next(Stance stance) {
		return manager.nextShot(stance, 1, 0.1);
	}

	/** The first shot after a long pause. */
	private double first(Stance stance) {
		now += 60_000;
		return next(stance);
	}

}
