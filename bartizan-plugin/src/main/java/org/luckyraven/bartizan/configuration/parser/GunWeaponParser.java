package org.luckyraven.bartizan.configuration.parser;

import com.cryptomorin.xseries.XMaterial;
import com.cryptomorin.xseries.particles.XParticle;
import lombok.CustomLog;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.InvalidConfigurationException;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;
import org.luckyraven.bartizan.api.weapon.dto.RecoilData;
import org.luckyraven.bartizan.api.weapon.dto.SpreadData;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.Severity;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.configuration.parser.AmmunitionSectionParser.ParsedAmmo;
import org.luckyraven.bartizan.api.weapon.dto.AmmunitionData;
import org.luckyraven.bartizan.api.weapon.dto.BouncyData;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Shape;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Trigger;
import org.luckyraven.bartizan.api.weapon.dto.ProjectileData;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;
import org.luckyraven.bartizan.api.weapon.dto.VisualData;
import org.luckyraven.bartizan.api.weapon.ProjectileType;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.util.BlockGroupResolver;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Parses the {@code Shoot:} section of a GUN weapon YAML and constructs a {@link GunWeapon}. Ammunition is required for
 * guns — throws if the {@code Ammunition} section is absent or invalid.
 */
@CustomLog
public class GunWeaponParser {

	private final AmmunitionSectionParser ammoParser;

	public GunWeaponParser(AmmunitionManager ammunitionManager) {
		this.ammoParser = new AmmunitionSectionParser(ammunitionManager);
	}

	/**
	 * Reads a gun. {@code root} is the file laid over its class, so every number and every technical key is there; what
	 * the file leaves out or writes wrong comes from the class.
	 */
	public GunWeapon parse(NodeReader root, NodeReader shoot, ConfigReport report, WeaponBaseData base, GunFile file)
			throws InvalidConfigurationException {
		SelectiveFireSectionParser.ParsedSelectiveFire modes =
				SelectiveFireSectionParser.parse(shoot, report, base.fileName());

		Set<String> fromClass = new TreeSet<>();
		GunNumbers  numbers   = GunNumbers.open(file, root, "Stats", fromClass);

		double damage = numbers.number("Damage", GunStat.DAMAGE.getLowest(), GunStat.DAMAGE.getHighest());
		double far    = numbers.partner("Damage_Far", "Damage", damage, GunStat.DAMAGE.getHighest());
		double range  = numbers.number("Range", GunStat.RANGE.getLowest(), GunStat.RANGE.getHighest());
		double full   = numbers.partner("Full_Damage_To", "Range", range, GunStat.RANGE.getHighest());
		if (full > range) {
			numbers.warn("Full_Damage_To", GunNumbers.plain(full) + " is beyond the Range of " + GunNumbers.plain(range) +
			                               ". The damage never falls.");
		}
		int     magazine   = numbers.whole("Magazine", 1, (int) GunStat.MAGAZINE.getHighest());
		boolean oneByOne   = numbers.flag("Reload_One_By_One");
		double  reloadTime = stat(numbers, GunStat.RELOAD_TIME);

		GunNumbers recoil = numbers.block("Recoil");
		double     up     = recoil.number("Up", GunStat.RECOIL.getLowest(), GunStat.RECOIL.getHighest());

		Map<GunStat, Double> stats = new EnumMap<>(GunStat.class);
		stats.put(GunStat.DAMAGE, damage);
		stats.put(GunStat.RANGE, range);
		stats.put(GunStat.MAGAZINE, (double) magazine);
		stats.put(GunStat.RELOAD_TIME, reloadTime);
		stats.put(GunStat.RECOIL, up);
		for (GunStat stat : List.of(GunStat.HEAD, GunStat.ARMOR_PIERCING, GunStat.FIRE_RATE, GunStat.AIM_TIME,
		                            GunStat.ZOOM, GunStat.MOVE_SPEED)) {
			stats.put(stat, stat(numbers, stat));
		}

		ProjectileType type       = ProjectileType.BULLET;
		NodeReader     projectile = NodeReader.of(shoot.get("Projectile").asMapping().orEmpty(), report);
		String         typeName   = projectile.get("Type").asString().orNull();
		if (typeName != null) type = ProjectileType.getType(typeName);

		ParsedAmmo ammo = ammoParser.parseGun(root, report, magazine, reloadTime, oneByOne);

		ProjectileData projectileData = ProjectileData.builder()
		                                              .speed(projectile.get("Speed").asDouble().min(0).orDefault(4.0))
		                                              .type(type)
		                                              .damage(damage)
		                                              .consumed(projectile.get("Consumed_Amount").asInt().min(1).orDefault(1))
		                                              .perShot(numbers.whole("Burst", 1, 100))
		                                              .fireRate(stats.get(GunStat.FIRE_RATE))
		                                              .distance((int) Math.round(range))
		                                              .particle(projectile.get("Particle").asBool().orDefault(false))
		                                              .gravity(projectile.get("Gravity").asDouble().orDefault(0.0))
		                                              .pellets(numbers.whole("Pellets", 1, 100))
		                                              .drag(projectile.get("Drag").asDouble().min(0).max(1).orDefault(0.0))
		                                              .visual(parseVisual(projectile, type, report, base.fileName()))
		                                              .bouncy(parseBouncy(projectile, report))
		                                              .extinguishInWater(projectile.get("Extinguish_In_Water").asBool()
		                                                                           .orDefault(false))
		                                              .aliveTicks(projectile.get("Alive_Ticks").asInt().min(0).orDefault(0))
		                                              .trail(parseTrail(projectile, report, base.fileName()))
		                                              .build();

		// Weapon_Consumed.Time is read by WeaponAddon, for every kind of weapon
		int         consumedOnShot = 0;
		MappingNode consumed       = shoot.get("Weapon_Consumed").asMapping().orNull();
		if (consumed != null) {
			consumedOnShot = NodeReader.of(consumed, report).get("Consume_On_Shot").asInt().min(0).orDefault(0);
		}

		GunWeapon gun = new GunWeapon(null, base.fileName(), base.displayName(), base.category(), base.material(),
		                              base.customModelData(), base.durability(), base.lore(), base.dropHologram(),
		                              base.deathMessages(), modes.current(), consumedOnShot, projectileData,
		                              ammo.reload(), ammo.ammo());

		gun.setAllowedSelectiveFires(modes.allowed());
		gun.setStats(GunStats.of(stats));
		gun.setGunClass(file.kind());
		gun.setSpreadData(spread(numbers.block("Spread")));
		gun.setRecoilData(new RecoilData(up, recoil.partner("Side", "Up", up, GunStat.RECOIL.getHighest()),
		                                 recoil.number("Push", 0, 0.5), recoil.number("Power_Up", 0, 0.5)));

		DamageData damageData = gun.getDamageData();
		damageData.setFarShare(damage > 0 ? far / damage : 1.0);
		damageData.setFullShare(Math.min(1.0, full / range));
		damageData.setLegs(numbers.number("Legs", 0, GunStat.HEAD.getHighest()));
		readHit(projectile, damageData, report);

		NodeReader explosion = NodeReader.of(projectile.get("Explosion").asMapping().orEmpty(), report);
		gun.setExplosionData(ExplosionSectionParser.parse(explosion, new ExplosionSectionParser.LegacyDefaults(
				3.0, 0, 0, damageData.getKnockback(), damageData.isOwnerImmunity(), damageData.isIgnoreTeams(),
				Shape.SPHERE, new ExplosionData.Detonation(Set.of(Trigger.BLOCK, Trigger.ENTITY), 0, 0)), report));

		GunNumbers npc = GunNumbers.open(file, root, "Npc", fromClass);
		gun.setNpcTrigger(new GunWeapon.NpcTrigger(npc.whole("Rounds", 1, 100), npc.whole("Pause", 1, 1200)));

		gun.setClassValues(Set.copyOf(fromClass));
		gun.setStatNumbers(numbers.shown());
		return gun;
	}

	private static double stat(GunNumbers numbers, GunStat stat) {
		return numbers.number(stat.getKey(), stat.getLowest(), stat.getHighest());
	}

	private static SpreadData spread(GunNumbers spread) {
		double standing = spread.number("Standing", 0, 90);
		return new SpreadData(standing, spread.partner("Sneaking", "Standing", standing, 90), spread.number("Aiming", 0, 90),
		                      spread.number("Walking", 0, 90), spread.number("Jumping", 0, 90),
		                      spread.number("Per_Shot", 0, 90), spread.number("Maximum", 0, 90),
		                      spread.number("Recovery", 0, 60));
	}

	/** What a hit does besides its damage. All of it is optional. */
	private static void readHit(NodeReader projectile, DamageData data, ConfigReport report) {
		data.setFireTicks(projectile.get("Fire_Ticks").asInt().min(0).orDefault(0));
		data.setArmorDamage(projectile.get("Armor_Damage").asInt().min(0).orDefault(0));
		data.setOwnerImmunity(projectile.get("Owner_Immunity").asBool().orDefault(false));
		data.setIgnoreTeams(projectile.get("Ignore_Teams").asBool().orDefault(false));
		// absent keeps the push of Minecraft; any number, 0 too, replaces it
		if (projectile.has("Knockback")) data.setKnockback(projectile.get("Knockback").asDouble().orDefault(0.0));

		MappingNode critical = projectile.get("Critical_Hit").asMapping().orNull();
		if (critical == null) return;

		NodeReader crit = NodeReader.of(critical, report);
		data.setCriticalHitChance(crit.get("Chance").asInt().min(0).max(100).orDefault(0));
		data.setCriticalHitDamage(crit.get("Amount").asDouble().min(0).orDefault(0.0));
	}

	/**
	 * {@code Projectile.Visual} (gate {@code HI} part b): which cosmetic entity the stepped-flight task drives.
	 * Absent entirely, or missing just {@code Type}, falls back to the historical hardcoded visual — {@code
	 * fireball} for ROCKET, {@code firework} for every other type (FLARE). An unrecognised {@code Type} string is
	 * a {@link Severity#WARNING} falling back to that same type-based default, rather than failing the load.
	 */
	private static VisualData parseVisual(NodeReader projectile, ProjectileType type, ConfigReport report,
	                                      String fileName) {
		VisualData.VisualType fallback = type == ProjectileType.ROCKET
		                                  ? VisualData.VisualType.FIREBALL
		                                  : VisualData.VisualType.FIREWORK;

		MappingNode visualSection = projectile.get("Visual").asMapping().orNull();
		if (visualSection == null) {
			return new VisualData(fallback, null, 0, null);
		}

		NodeReader visual = NodeReader.of(visualSection, report);
		String     raw    = visual.get("Type").asString().orNull();

		VisualData.VisualType visualType = fallback;
		if (raw != null) {
			try {
				visualType = VisualData.VisualType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException exception) {
				ConfigNode node = visual.get("Type").node();
				report.add(Severity.WARNING, node != null ? node.location() : visualSection.location(),
				          childPath(visual, "Type"),
				          "unknown Projectile.Visual.Type '" + raw + "' in weapon '" + fileName + "'",
				          "projectile.unknown_visual_type");
			}
		}

		Material item  = resolveMaterial(visual.get("Item").asString().orNull());
		int      cmd   = visual.get("Custom_Model_Data").asInt().min(0).orDefault(0);
		Material block = resolveMaterial(visual.get("Block").asString().orNull());

		return new VisualData(visualType, item, cmd, block);
	}

	@Nullable
	private static Material resolveMaterial(@Nullable String materialName) {
		if (materialName == null) return null;
		return XMaterial.matchXMaterial(materialName).map(XMaterial::get).orElse(null);
	}

	/**
	 * {@code Projectile.Bouncy} (gate {@code HI} part b): {@code Default} is the multiplier applied to any block
	 * not otherwise listed ({@code 0.0} = no bounce — matches the historical behaviour of terminating on first
	 * block contact); every other key is a material or {@link BlockGroupResolver} block-group name with its own
	 * multiplier. Absent entirely -&gt; {@code null}, meaning every block hit still terminates the projectile.
	 */
	@Nullable
	private static BouncyData parseBouncy(NodeReader projectile, ConfigReport report) {
		MappingNode bouncySection = projectile.get("Bouncy").asMapping().orNull();
		if (bouncySection == null) return null;

		NodeReader bouncy   = NodeReader.of(bouncySection, report);
		double     fallback = bouncy.get("Default").asDouble().min(0).orDefault(0.0);

		Map<Material, Double> perMaterial = new HashMap<>();
		for (String key : bouncy.keys()) {
			if (key.equalsIgnoreCase("Default")) continue;

			double multiplier = bouncy.get(key).asDouble().min(0).orDefault(fallback);
			for (Material material : BlockGroupResolver.resolve(key)) {
				perMaterial.put(material, multiplier);
			}
		}

		return new BouncyData(fallback, perMaterial);
	}

	/**
	 * {@code Projectile.Trail} (gate {@code HI} part b): a particle spawned once at the projectile's position
	 * every tick. Absent -&gt; {@code null} (no trail). An unrecognised particle name is a
	 * {@link Severity#WARNING} — the trail is simply skipped at runtime rather than failing the load.
	 */
	@Nullable
	private static Particle parseTrail(NodeReader projectile, ConfigReport report, String fileName) {
		String raw = projectile.get("Trail").asString().orNull();
		if (raw == null) return null;

		Particle trail = XParticle.of(raw).map(XParticle::get).orElse(null);
		if (trail == null) {
			ConfigNode node = projectile.get("Trail").node();
			report.add(Severity.WARNING, node != null ? node.location() : projectile.mapping().location(),
			          childPath(projectile, "Trail"),
			          "'" + raw + "' is not a recognised particle in weapon '" + fileName + "' — no trail will be drawn",
			          "projectile.unknown_trail");
		}
		return trail;
	}

	private static String childPath(NodeReader parent, String key) {
		String parentPath = parent.mapping().path();
		return parentPath == null || parentPath.isEmpty() ? key : parentPath + "." + key;
	}

}
