package org.luckyraven.bartizan.api.weapon;

import lombok.Getter;
import lombok.Setter;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.attachment.GunAttachments;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.AmmunitionData;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ProjectileData;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Getter
@Setter
public class GunWeapon extends Weapon {

	// Gun-specific immutable configuration
	private final ProjectileData projectileData;
	private final int            weaponConsumedOnShot;

	// Gun-specific mutable configuration
	private DamageData    damageData;
	/**
	 * Gate {@code HI-a} — the unified AOE explosion config for ROCKET/FLARE projectiles. Default-constructed like
	 * {@link #damageData}; {@code GunWeaponParser} lowers the legacy {@code Damage.Explosion_*} keys into it via
	 * {@code ExplosionSectionParser} so existing rocket configs behave identically.
	 */
	private ExplosionData explosionData;

	/** Every number of this gun, worked out in one place. Shooting, bars and placeholders all read it. */
	private GunStats    stats;
	/** {@code Class} of the gun file, {@code null} for a gun made in code. */
	@Nullable
	private GunClass    gunClass;
	/** The {@code Stats} keys the gun file left out, so the class filled them. */
	private Set<String> classValues = Set.of();
	// every number under Stats as it was read, in the order of the file format
	private Map<String, String> statNumbers = Map.of();
	private NpcTrigger  npcTrigger  = new NpcTrigger(1, 5);
	/** What hangs on this gun, as its item said at the last use. {@link #stats} already counts it. */
	private GunAttachments attachments = GunAttachments.NONE;

	/**
	 * {@code Npc} of the gun file: what one pull of the trigger does for police and other computer players.
	 *
	 * @param rounds rounds for one pull, at the rate of the gun
	 * @param pause weapon ticks until the next pull
	 */
	public record NpcTrigger(int rounds, int pause) {
	}

	public GunWeapon(UUID uuid, String name, String displayName, WeaponType category, Material material,
	                 int customModelData, short durability, List<String> lore, boolean dropHologram,
	                 @Nullable List<String> deathMessages, SelectiveFire selectiveFire, int weaponConsumedOnShot,
	                 ProjectileData projectileData, @Nullable ReloadData reloadData,
	                 @Nullable AmmunitionData ammunitionData) {
		super(uuid, name, displayName, category, material, customModelData, durability, lore, dropHologram,
		      deathMessages, reloadData, ammunitionData);
		this.projectileData       = projectileData;
		this.weaponConsumedOnShot = weaponConsumedOnShot;
		this.setCurrentSelectiveFire(selectiveFire);

		this.damageData    = new DamageData();
		this.explosionData = new ExplosionData();
		this.stats         = fileStats();
	}

	/** The plain numbers this gun was built with. The gun file adds the rest with {@link #setStats}. */
	private GunStats fileStats() {
		Map<GunStat, Double> numbers = new EnumMap<>(GunStat.class);
		numbers.put(GunStat.HEAD, 1.0);
		numbers.put(GunStat.MOVE_SPEED, 100.0);
		if (projectileData != null) {
			numbers.put(GunStat.DAMAGE, projectileData.getDamage());
			numbers.put(GunStat.RANGE, (double) projectileData.getDistance());
			numbers.put(GunStat.FIRE_RATE, projectileData.getFireRate());
		}
		if (getAmmunitionData() != null) {
			numbers.put(GunStat.MAGAZINE, (double) getAmmunitionData().getMaxMagCapacity());
		}
		if (getReloadData() != null) numbers.put(GunStat.RELOAD_TIME, getReloadData().getCooldown());
		return GunStats.of(numbers);
	}

	/** Rounds one click fires in the current mode. */
	public int roundsPerPull() {
		return getCurrentSelectiveFire() == SelectiveFire.BURST ? Math.max(1, projectileData.getPerShot()) : 1;
	}

	// --- Magazine override (uses projectile consumed amount per shot) ---

	@Override
	public int getMagazineSize() {
		// asked by the constructor of Weapon, before the numbers of this gun exist
		return getAmmunitionData() == null || stats == null ? super.getMagazineSize() : (int) stats.get(GunStat.MAGAZINE);
	}

	@Override
	public double getReloadSeconds() {
		return stats.get(GunStat.RELOAD_TIME);
	}

	@Override
	public boolean consumeShot() {
		if (isMagazineEmpty()) return false;
		setCurrentMagCapacity(Math.max(0, getCurrentMagCapacity() - projectileData.getConsumed()));
		return true;
	}

	// --- Overrides ---

	@Override
	public int resolveCustomModelData(SkinState state) {
		int look = attachments.customModelData();
		return look > 0 ? look : super.resolveCustomModelData(state);
	}

	@Override
	public GunWeapon copyWithUUID(UUID newUuid) {
		GunWeapon copy = this.clone();
		copy.setUUID(newUuid);
		return copy;
	}

	@Override
	public GunWeapon clone() {
		// super.clone() (Weapon.clone()) performs Object.clone() + initClone(),
		// covering tags, durabilityData, sounds, reloadActionBarData,
		// modifiersData, recoilData, scopeData, spreadData,
		// recoil/spread managers, durabilityCalculator, currentMagCapacity, and reload.
		GunWeapon copy = (GunWeapon) super.clone();

		// Clone Gun-specific mutable data
		copy.damageData    = this.damageData.clone();
		copy.explosionData = this.explosionData.clone();

		return copy;
	}

	@Override
	public int compareTo(@NotNull Weapon other) {
		int base = super.compareTo(other);
		if (base != 0 || !(other instanceof GunWeapon otherGunWeapon)) return base;
		return Comparator.<GunWeapon, Double>comparing(
								 g -> g.projectileData != null ? g.projectileData.getSpeed() : 0.0)
		                 .thenComparing(g -> g.projectileData != null ? g.projectileData.getType().name() : "")
		                 .thenComparingDouble(g -> g.projectileData != null ? g.projectileData.getDamage() : 0.0)
		                 .thenComparingInt(g -> g.projectileData != null ? g.projectileData.getConsumed() : 0)
		                 .thenComparingInt(g -> g.projectileData != null ? g.projectileData.getPerShot() : 0)
		                 .thenComparingDouble(g -> g.stats.get(GunStat.FIRE_RATE))
		                 .thenComparingInt(g -> g.projectileData != null ? g.projectileData.getDistance() : 0)
		                 .thenComparing(g -> g.projectileData != null && g.projectileData.isParticle())
		                 .thenComparingInt(
								 g -> g.getAmmunitionData() != null ? g.getAmmunitionData().getMaxMagCapacity() : 0)
		                 .thenComparingDouble(Weapon::getReloadSeconds)
		                 .thenComparing(GunWeapon::ammoTypeNameForComparison)
		                 .thenComparingInt(
								 g -> g.getAmmunitionData() != null ? g.getAmmunitionData().getConsumeRate() : 0)
		                 .thenComparingInt(g -> g.getAmmunitionData() != null ? g.getAmmunitionData().getRestore() : 0)
		                 .thenComparing(g -> g.getReloadData() != null ? g.getReloadData().getType().name() : "")
		                 .compare(this, otherGunWeapon);
	}

	/**
	 * {@code AmmunitionData#getAmmoType()} is {@code null} for {@code Ammo_Type: none}, so this reads it through a
	 * null-safe accessor rather than inlining another {@code != null ? ... : ""} ternary into the comparator chain.
	 */
	private static String ammoTypeNameForComparison(GunWeapon gun) {
		AmmunitionData data = gun.getAmmunitionData();
		Ammunition     ammo = data != null ? data.getAmmoType() : null;
		return ammo != null ? ammo.getName() : "";
	}

}
