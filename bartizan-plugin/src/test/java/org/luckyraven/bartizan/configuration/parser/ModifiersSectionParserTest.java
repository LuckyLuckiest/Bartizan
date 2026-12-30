package org.luckyraven.bartizan.configuration.parser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.MeleeWeapon;
import org.luckyraven.bartizan.api.weapon.dto.ModifiersData;
import org.luckyraven.bartizan.api.weapon.modifiers.action.PenetrationModifier;
import org.luckyraven.keystone.persistence.config.ConfigDocument;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.Severity;

import java.io.StringReader;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Covers {@link ModifiersSectionParser}'s {@code Pierce_Entities} sugar (weapons-roadmap.md gate {@code HE} part
 * b): it fills an entities-only {@link PenetrationModifier} when no {@code Penetration} string is configured, and
 * defers to an explicit {@code Penetration} (with a warning) when both are given.
 */
@DisplayName("ModifiersSectionParser — Pierce_Entities sugar")
class ModifiersSectionParserTest {

	private static final Path FIXTURE = Path.of("weapon.yml");

	@Test
	@DisplayName("Pierce_Entities alone sets an entities-only PenetrationModifier")
	void pierceEntities_noPenetration_setsSugarPenetration() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Pierce_Entities: 3
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(new PenetrationModifier(0, 3, 0.0), weapon.getModifiersData().getPenetration());
		assertTrue(report.issues().stream().noneMatch(issue -> issue.severity() == Severity.WARNING));
	}

	@Test
	@DisplayName("Penetration wins over Pierce_Entities when both are configured, with a warning")
	void bothConfigured_penetrationWinsWithWarning() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Penetration: 2-3-0.25
				   Pierce_Entities: 9
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(new PenetrationModifier(2, 3, 0.25), weapon.getModifiersData().getPenetration());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.pierce_entities_and_penetration")));
	}

	@Test
	@DisplayName("neither key configured -> no PenetrationModifier, no warning")
	void neitherConfigured_noPenetration() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Flat_Damage: 0.0
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(null, weapon.getModifiersData().getPenetration());
		assertTrue(report.issues().stream().noneMatch(issue -> issue.severity() == Severity.WARNING));
	}

	@Test
	@DisplayName("BZ-CF-13: a malformed Penetration string warns instead of silently dropping")
	void malformedPenetration_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Penetration: 2-3
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(null, weapon.getModifiersData().getPenetration());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.penetration.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a malformed Ricochet entry warns instead of silently dropping")
	void malformedRicochet_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Ricochet:
				      - "3-GLASS-not_a_number"
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertTrue(weapon.getModifiersData().getRicochets().isEmpty());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.ricochet.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a malformed Tracer string warns instead of silently dropping")
	void malformedTracer_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Tracer: FF5500-true
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(null, weapon.getModifiersData().getTracer());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.tracer.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a malformed Armor_Piercing value warns instead of silently dropping")
	void malformedArmorPiercing_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Armor_Piercing: not_a_number
				""");
		MeleeWeapon weapon = mock(MeleeWeapon.class);
		when(weapon.getModifiersData()).thenReturn(new ModifiersData());

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(null, weapon.getModifiersData().getArmorPiercing());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.armor_piercing.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a malformed Flat_Damage value warns instead of silently dropping")
	void malformedFlatDamage_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Flat_Damage: not_a_number
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(null, weapon.getModifiersData().getFlatDamage());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.flat_damage.malformed")));
	}

	@Test
	@DisplayName("BZ-RT-13: a Break_Blocks entry with hits 0 warns and the resulting modifier clamps to 1")
	void breakBlocksZeroHits_warnsAndClampsToOne() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Break_Blocks:
				      - "GLASS-0"
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertEquals(1, weapon.getModifiersData().getBreakBlocks().size());
		assertEquals(1, weapon.getModifiersData().getBreakBlocks().get(0).hitsRequired(),
		            "hits: 0 must not reach BlockDamageManager as 0 (divide-by-zero on the first hit)");
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.break_blocks.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a Break_Blocks entry with a non-numeric hits value warns instead of vanishing")
	void breakBlocksNonNumericHits_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Break_Blocks:
				      - "GLASS-abc"
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertTrue(weapon.getModifiersData().getBreakBlocks().isEmpty());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.break_blocks.malformed")));
	}

	@Test
	@DisplayName("BZ-CF-13: a Break_Blocks entry with the wrong number of parts warns instead of vanishing")
	void breakBlocksWrongPartCount_warns() {
		ConfigReport report = new ConfigReport();
		NodeReader   root   = rootReaderFor(report, """
				Modifiers:
				   Break_Blocks:
				      - "GLASS"
				""");
		GunWeapon weapon = WeaponFixtures.gunWeapon(30, 1);

		ModifiersSectionParser.apply(root, weapon, report);

		assertTrue(weapon.getModifiersData().getBreakBlocks().isEmpty());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("modifiers.break_blocks.malformed")));
	}

	private NodeReader rootReaderFor(ConfigReport report, String yaml) {
		ConfigDocument doc = new ConfigParser().parse(FIXTURE, new StringReader(yaml), report);
		return NodeReader.of(doc.root(), report);
	}

}
