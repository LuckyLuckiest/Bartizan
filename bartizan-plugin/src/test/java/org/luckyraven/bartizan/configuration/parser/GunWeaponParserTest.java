package org.luckyraven.bartizan.configuration.parser;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.BouncyData;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;
import org.luckyraven.bartizan.api.weapon.dto.ProjectileData;
import org.luckyraven.bartizan.api.weapon.dto.RecoilData;
import org.luckyraven.bartizan.api.weapon.dto.SpreadData;
import org.luckyraven.bartizan.api.weapon.dto.VisualData;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.keystone.persistence.config.ConfigDocument;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.Severity;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the new {@code Shoot.Projectile.Damage} keys gate {@code HF} adds — {@code Dropoff}, the hit-zone deltas
 * ({@code Body}/{@code Arms}/{@code Legs}/{@code Feet}/{@code Back}), {@code Armor_Damage}, {@code Owner_Immunity},
 * {@code Ignore_Teams} and {@code Knockback} — including their defaults when unset. Also covers the
 * {@code Shoot.Projectile} keys gate {@code HI} part b adds — {@code Visual}, {@code Bouncy}, {@code Drag},
 * {@code Extinguish_In_Water}, {@code Alive_Ticks} and {@code Trail}.
 */
@DisplayName("GunWeaponParser")
class GunWeaponParserTest {

	private static final Path FIXTURE = Path.of("weapon.yml");

	private GunWeaponParser parser;
	private ConfigReport    report;

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	@BeforeEach
	void setUp() {
		parser = new GunWeaponParser(new AmmunitionManager());
		report = new ConfigReport();
	}

	@Test
	@DisplayName("the hit keys are optional: nothing burns, nobody is immune, the push of Minecraft stays")
	void hitKeys_absent_allDefault() throws Exception {
		DamageData dd = parse("").getDamageData();

		assertEquals(0, dd.getFireTicks());
		assertEquals(0, dd.getArmorDamage());
		assertFalse(dd.isOwnerImmunity());
		assertFalse(dd.isIgnoreTeams());
		assertNull(dd.getKnockback());
	}

	@Test
	@DisplayName("the hit keys stand under Shoot.Projectile, Knockback: 0 is present and not absent")
	void hitKeys_allSet() throws Exception {
		DamageData dd = parse("""
				Shoot:
				   Projectile:
				      Fire_Ticks: 40
				      Armor_Damage: 2
				      Owner_Immunity: true
				      Ignore_Teams: true
				      Knockback: 0
				      Critical_Hit:
				         Chance: 10
				         Amount: 1.5
				""").getDamageData();

		assertEquals(40, dd.getFireTicks());
		assertEquals(2, dd.getArmorDamage());
		assertTrue(dd.isOwnerImmunity());
		assertTrue(dd.isIgnoreTeams());
		assertEquals(0.0, dd.getKnockback(), 1e-9, "Knockback: 0 is present, not absent — must not be null");
		assertEquals(10, dd.getCriticalHitChance());
		assertEquals(1.5, dd.getCriticalHitDamage(), 1e-9);
	}

	@Test
	@DisplayName("every number of Stats reaches the gun")
	void stats_reachTheGun() throws Exception {
		GunWeapon gun = parse("""
				Stats:
				   Damage: 10
				   Damage_Far: 6
				   Range: 50
				   Full_Damage_To: 20
				   Head: 2.5
				   Legs: 0.7
				   Armor_Piercing: 0.3
				   Fire_Rate: 700
				   Burst: 4
				   Pellets: 3
				   Magazine: 25
				   Reload_Time: 2.45
				   Aim_Time: 0.3
				   Zoom: 3
				   Move_Speed: 90
				   Spread:
				      Standing: 2
				      Sneaking: 1.5
				      Aiming: 0.5
				      Walking: 1
				      Jumping: 5
				      Per_Shot: 0.2
				      Maximum: 3
				      Recovery: 0.6
				   Recoil:
				      Up: 0.9
				      Side: 0.4
				      Push: 0.1
				      Power_Up: 0.05
				""");

		Map<GunStat, Double> expected = new EnumMap<>(GunStat.class);
		expected.putAll(Map.of(GunStat.DAMAGE, 10.0, GunStat.RANGE, 50.0, GunStat.HEAD, 2.5, GunStat.ARMOR_PIERCING, 0.3,
		                       GunStat.FIRE_RATE, 700.0, GunStat.MAGAZINE, 25.0, GunStat.RELOAD_TIME, 2.45,
		                       GunStat.AIM_TIME, 0.3, GunStat.ZOOM, 3.0, GunStat.MOVE_SPEED, 90.0));
		expected.put(GunStat.RECOIL, 0.9);
		expected.put(GunStat.SPREAD, 1.0);
		assertEquals(GunStats.of(expected).toString(), gun.getStats().toString());

		assertEquals(0.6, gun.getDamageData().getFarShare(), 1e-9);
		assertEquals(0.4, gun.getDamageData().getFullShare(), 1e-9);
		assertEquals(0.7, gun.getDamageData().getLegs(), 1e-9);
		assertEquals(4, gun.getProjectileData().getPerShot());
		assertEquals(3, gun.getProjectileData().getPellets());
		assertEquals(10.0, gun.getProjectileData().getDamage(), 1e-9, "other plugins read it here");
		assertEquals(50, gun.getProjectileData().getDistance());
		assertEquals(25, gun.getMagazineSize());
		assertEquals(2.45, gun.getReloadSeconds(), 1e-9);
		assertEquals(new SpreadData(2, 1.5, 0.5, 1, 5, 0.2, 3, 0.6), gun.getSpreadData());
		assertEquals(new RecoilData(0.9, 0.4, 0.1, 0.05), gun.getRecoilData());
		assertTrue(report.issues().stream().noneMatch(issue -> issue.path().startsWith("Stats")
		                                                       || issue.path().startsWith("Npc")),
		           report.issues().toString());
	}

	@Test
	@DisplayName("Visual absent -> ROCKET defaults to fireball, FLARE defaults to firework")
	void visualAbsent_defaultsByType() throws Exception {
		GunWeapon rocket = parse("""
				Shoot:
				   Projectile:
				      Type: ROCKET
				""");
		assertEquals(VisualData.VisualType.FIREBALL, rocket.getProjectileData().getVisual().type());

		report = new ConfigReport();
		GunWeapon flare = parse("""
				Shoot:
				   Projectile:
				      Type: FLARE
				""");
		assertEquals(VisualData.VisualType.FIREWORK, flare.getProjectileData().getVisual().type());
	}

	@Test
	@DisplayName("full Visual: block parses Type/Item/Custom_Model_Data/Block")
	void visualFullBlock_parsesEveryKey() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Type: ROCKET
				      Visual:
				         Type: falling_block
				         Item: FEATHER
				         Custom_Model_Data: 7
				         Block: STONE
				""");

		VisualData visual = gun.getProjectileData().getVisual();
		assertEquals(VisualData.VisualType.FALLING_BLOCK, visual.type());
		assertEquals(Material.FEATHER, visual.item());
		assertEquals(7, visual.customModelData());
		assertEquals(Material.STONE, visual.block());
	}

	@Test
	@DisplayName("unknown Visual.Type is a WARNING and falls back to the type-based default")
	void visualUnknownType_warnsAndFallsBack() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Type: ROCKET
				      Visual:
				         Type: not_a_real_type
				""");

		assertEquals(VisualData.VisualType.FIREBALL, gun.getProjectileData().getVisual().type());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING
				         && issue.code().equals("projectile.unknown_visual_type")));
	}

	@Test
	@DisplayName("Bouncy: Default plus a per-material override resolved through BlockGroupResolver")
	void bouncy_defaultAndPerMaterial() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Bouncy:
				         Default: 0.2
				         GLASS: 0.6
				""");

		BouncyData bouncy = gun.getProjectileData().getBouncy();
		assertEquals(0.2, bouncy.defaultMultiplier(), 1e-9);
		assertEquals(0.6, bouncy.multiplierFor(Material.GLASS), 1e-9);
		assertEquals(0.2, bouncy.multiplierFor(Material.STONE), 1e-9, "unlisted material falls back to Default");
	}

	@Test
	@DisplayName("Bouncy absent -> null (every block hit still terminates the projectile)")
	void bouncyAbsent_isNull() throws Exception {
		GunWeapon gun = parse("");

		assertNull(gun.getProjectileData().getBouncy());
	}

	@Test
	@DisplayName("Drag/Extinguish_In_Water/Alive_Ticks/Trail default to 0/false/0/null")
	void newScalarKeys_absent_allDefault() throws Exception {
		GunWeapon gun = parse("");

		ProjectileData pd = gun.getProjectileData();
		assertEquals(0.0, pd.getDrag(), 1e-9);
		assertFalse(pd.isExtinguishInWater());
		assertEquals(0, pd.getAliveTicks());
		assertNull(pd.getTrail());
	}

	@Test
	@DisplayName("Drag/Extinguish_In_Water/Alive_Ticks/Trail all parse when set")
	void newScalarKeys_allSet() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Drag: 0.1
				      Extinguish_In_Water: true
				      Alive_Ticks: 150
				      Trail: FLAME
				""");

		ProjectileData pd = gun.getProjectileData();
		assertEquals(0.1, pd.getDrag(), 1e-9);
		assertTrue(pd.isExtinguishInWater());
		assertEquals(150, pd.getAliveTicks());
		assertEquals(Particle.FLAME, pd.getTrail());
	}

	@Test
	@DisplayName("unrecognised Trail particle is a WARNING and leaves the trail null")
	void trailUnknownParticle_warnsAndStaysNull() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Trail: not_a_real_particle
				""");

		assertNull(gun.getProjectileData().getTrail());
		assertTrue(report.issues().stream().anyMatch(
				issue -> issue.severity() == Severity.WARNING && issue.code().equals("projectile.unknown_trail")));
	}

	@Test
	@DisplayName("BZ-CF-03: Consumed_Amount omitted defaults to 1, not 0 (an omitted key must not grant infinite ammo)")
	void consumedAmount_absent_defaultsToOne() throws Exception {
		GunWeapon gun = parse("");

		assertEquals(1, gun.getProjectileData().getConsumed());
	}

	@Test
	@DisplayName("BZ-CF-03: Consumed_Amount: 0 is clamped up to 1")
	void consumedAmount_zero_clampedToOne() throws Exception {
		GunWeapon gun = parse("""
				Shoot:
				   Projectile:
				      Consumed_Amount: 0
				""");

		assertEquals(1, gun.getProjectileData().getConsumed());
	}

	/** The lines on top of a rifle with endless ammunition. */
	private GunWeapon parse(String yaml) throws Exception {
		ConfigDocument doc  = new ConfigParser().parse(FIXTURE, new StringReader("""
				Class: Rifle
				Ammunition:
				   Ammo_Type: none
				""" + yaml), report);
		GunFile    file  = GunFile.read(NodeReader.of(doc.root(), report), "test_gun");
		NodeReader root  = NodeReader.of(file.merged(), report);
		NodeReader shoot = NodeReader.of(root.get("Shoot").asMapping().orNull(), report);

		WeaponBaseData base = new WeaponBaseData("test_gun", "&bTest Gun", WeaponType.GUN, Material.STICK, 0,
		                                         (short) 100, List.of(), false, null);

		return parser.parse(root, shoot, report, base, file);
	}

}
