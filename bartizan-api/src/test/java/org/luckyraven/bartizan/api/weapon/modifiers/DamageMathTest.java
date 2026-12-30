package org.luckyraven.bartizan.api.weapon.modifiers;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pure-math coverage for {@link DamageMath} (weapons-roadmap.md gate {@code HF}).
 */
@DisplayName("DamageMath — percent multiplier, explosion knockback")
class DamageMathTest {

	@Test
	@DisplayName("percentMultiplier: 0 sum -> 1x, positive/negative sums scale linearly")
	void percentMultiplier_scalesLinearly() {
		assertEquals(1.0, DamageMath.percentMultiplier(0), 1e-9);
		assertEquals(1.5, DamageMath.percentMultiplier(50), 1e-9);
		assertEquals(0.8, DamageMath.percentMultiplier(-20), 1e-9);
	}

	@Test
	@DisplayName("percentMultiplier: floored at 0 — a large negative sum never goes negative")
	void percentMultiplier_flooredAtZero() {
		assertEquals(0.0, DamageMath.percentMultiplier(-200), 1e-9);
	}

	@Test
	@DisplayName("explosionKnockbackFactor: full knockback at the blast centre, tapering to 0 at the radius")
	void explosionKnockbackFactor_taper() {
		assertEquals(10.0, DamageMath.explosionKnockbackFactor(10.0, 0.0, 4.0), 1e-9);
		assertEquals(5.0, DamageMath.explosionKnockbackFactor(10.0, 2.0, 4.0), 1e-9);
		assertEquals(0.0, DamageMath.explosionKnockbackFactor(10.0, 4.0, 4.0), 1e-9);
	}

	@Test
	@DisplayName("explosionKnockbackFactor: zero/negative knockback or radius is always 0")
	void explosionKnockbackFactor_zeroInputs() {
		assertEquals(0.0, DamageMath.explosionKnockbackFactor(0.0, 1.0, 4.0), 1e-9);
		assertEquals(0.0, DamageMath.explosionKnockbackFactor(10.0, 1.0, 0.0), 1e-9);
	}

}
