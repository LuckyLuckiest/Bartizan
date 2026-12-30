package org.luckyraven.bartizan.api.weapon.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.exception.PluginException;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DamageData implements Cloneable {

	private double explosionDamage;
	/**
	 * AOE blast radius in blocks. Authored separately from {@link #explosionDamage}: the two were conflated before
	 * 0.8.3, which turned a {@code Explosion_Damage: 50} rocket into a 50-block-radius blast.
	 */
	private double explosionRadius;
	private int    fireTicks;
	private int    criticalHitChance;
	private double criticalHitDamage;

	/** {@code Stats.Damage_Far} as a part of {@code Stats.Damage}, so a changed damage keeps its share far away. */
	private double farShare  = 1.0;
	/** {@code Stats.Full_Damage_To} as a part of {@code Stats.Range}. */
	private double fullShare = 1.0;
	/** {@code Stats.Legs}: damage times this in legs and feet. */
	private double legs      = 1.0;

	/**
	 * {@code Projectile.Armor_Damage} — durability damage dealt to each worn armour piece per gun hit (gate {@code HF},
	 * §3). {@code 0} (default) never touches armour.
	 */
	private int armorDamage;

	/**
	 * {@code Projectile.Owner_Immunity} / {@code Projectile.Ignore_Teams} (gate {@code HF}, §4). Both default {@code false}
	 * so existing self/teammate damage is unchanged unless a weapon opts in. Resolved via {@code DamageRules}.
	 */
	private boolean ownerImmunity;
	private boolean ignoreTeams;

	/**
	 * {@code Projectile.Knockback} — {@code null} (absent) leaves vanilla knockback untouched; any non-null value
	 * (including {@code 0}) replaces it with {@code shotDir * knockback} on a direct gun hit, and adds a falloff
	 * vector on a rocket explosion (gate {@code HF}, §6).
	 */
	@Nullable
	private Double knockback;

	@Override
	public DamageData clone() {
		try {
			return (DamageData) super.clone();
		} catch (CloneNotSupportedException exception) {
			throw new PluginException(exception);
		}
	}

}
