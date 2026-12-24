package org.luckyraven.bartizan.api.wearable;

import com.google.common.collect.Multimap;
import java.lang.reflect.Method;
import lombok.Builder;
import lombok.Getter;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.util.Placeholder;
import org.luckyraven.keystone.util.ChatUtil;
import org.luckyraven.bartizan.api.item.AttributeModifiers;
import org.luckyraven.bartizan.api.weapon.dto.EffectsData;
import org.luckyraven.bartizan.api.weapon.dto.HandlingData;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Represents a configurable armor piece within the Bartizan damage pipeline (bartizan.md §1.6(6) rewrite of
 * Gangland's {@code gangland-item} {@code Wearable}).
 *
 * <p>A {@code Wearable} can be:
 * <ul>
 *   <li><b>Registered</b> - defined in {@code wearables.yml} and stamped onto an ItemStack via
 *       {@link #buildItem()}, identifiable by an NBT key.</li>
 *   <li><b>Temporary</b> - created on-the-fly from a vanilla armor ItemStack via
 *       {@link #fromItemStack(ItemStack)}. Temporary wearables are never added to the main
 *       registry.</li>
 * </ul>
 *
 * <p>Traits are keyed by lower-case string (not an enum - Bartizan has no compile-time trait catalogue) and
 * jetpack-specific data lives in {@link #extraTags()} (a generic {@code Map<String,Object>}) rather than dedicated
 * fields - see {@link #traits()} / {@link #traitLevel(String)} / {@link #extraTags()}. Consumers that need to know
 * whether a wearable is a jetpack test {@code extraTags().containsKey("fuel")}.
 *
 * <p>When {@code ProjectileDamage} needs to apply armor damage reduction it calls
 * {@code WearableService.resolveWearable(ItemStack)} for each worn piece. That method first checks
 * the registry; if the item is not registered it falls back to a temporary wearable so vanilla
 * armor always contributes some reduction.
 */
@Builder
@Getter
public class Wearable {

	public static final String NBT_KEY = "wearable";

	/**
	 * Per-trait {@code {maxLevel, effectPerLevel}} table, ported verbatim from Gangland's {@code WearableTrait}
	 * enum (bartizan.md §1.6(6) - copy the numbers, do not re-derive them).
	 */
	private static final Map<String, double[]> TRAIT_TABLE = Map.ofEntries(
			Map.entry("reinforced", new double[]{4, 0.05}),
			Map.entry("bulletproof", new double[]{3, 0.04}),
			Map.entry("padded", new double[]{2, 0.08}),
			Map.entry("toughened", new double[]{3, 0.10}),
			Map.entry("fire_resistant", new double[]{2, 0.25}),
			Map.entry("reactive", new double[]{3, 0.02}),
			Map.entry("lightweight", new double[]{2, 0.0}),
			Map.entry("fuel_efficient", new double[]{2, 0.10}),
			Map.entry("sealed", new double[]{3, 0}),
			// gate HL, §3: insulated (beam/energy damage reduction, WearableService#applyInsulatedReduction),
			// night_vision (worn effect only — no numeric bonus, mirrors sealed/lightweight's 0 perLevel),
			// swift (a MOVEMENT_SPEED ADD_SCALAR modifier stamped at build time, see #buildItem).
			Map.entry("insulated", new double[]{3, 0.08}),
			Map.entry("night_vision", new double[]{1, 0}),
			Map.entry("swift", new double[]{3, 0.05})
	);

	private final Material             material;
	private final int                  customModelData;
	private final String               name;
	private final List<String>         lore;
	private final String               wearableKey;
	private final Map<String, Integer> traits;
	private final double               baseDamageReduction;
	@Nullable
	private final Color                leatherColor;
	private final boolean              temporary;

	/**
	 * {@code true} for a {@code WearableCatalog.register}-registered entry (WS7-D4): an armour identity + traits
	 * handed to Bartizan by another plugin, damage-reduction/effects only. Bartizan never builds, converts, gives,
	 * lists or serialises an external wearable — the owning plugin does; see {@code WearableCatalog.register}'s
	 * javadoc for the full contract.
	 */
	@Builder.Default
	private final boolean external = false;

	/**
	 * {@code Attributes:} — Bukkit attribute modifiers stamped on the piece's own armour slot group (gate
	 * {@code HL}, §2), stamped via the same {@link AttributeModifiers#apply} helper {@code Weapon} uses.
	 */
	@Builder.Default
	private final List<HandlingData.AttributeEntry> attributes = List.of();

	/** {@code Set:} — the lower-case {@code Sets.<name>} this piece counts towards, or {@code null} for none. */
	@Nullable
	private final String set;

	/**
	 * {@code Effects_While_Worn:} — raw {@code EFFECT-duration-amplifier} tokens, re-applied periodically by
	 * {@code WearableEffectsService} while worn (duration replaced by the service's own cadence; a raw amplifier
	 * of {@code -1} skips that token — gate {@code HL}, §5).
	 */
	@Builder.Default
	private final List<String> effectsWhileWorn = List.of();

	/**
	 * {@code Effects:} — {@code On_Equip}/{@code On_Unequip}/{@code On_Hit_Taken} (gate {@code HL}, §5), parsed by
	 * the same {@code EffectsSectionParser} a weapon's {@code Effects:} block goes through.
	 */
	@Builder.Default
	private final EffectsData effects = EffectsData.empty();

	/**
	 * Arbitrary extra NBT-stampable data (jetpack fuel/thrust/glide scalars, nested sound config, …) parsed
	 * generically from {@code wearables.yml}'s {@code Extra_Tags:} block. Only top-level {@code String} /
	 * {@code Integer} / {@code Double} values are stamped onto the built item's NBT; nested {@code Map} values
	 * (e.g. the jetpack {@code Sounds:} block) are readable via {@link #extraTags()} but never stamped.
	 */
	@Nullable
	private final Map<String, Object> extraTags;

	/**
	 * Placeholder resolver injected by {@code WearableAddon} at load time via the builder so {@link #buildItem(Player)}
	 * can resolve configured PlaceholderAPI placeholders in the display name and lore.
	 */
	@Nullable
	private final Placeholder placeholder;

	/**
	 * Extra generic damage reduction from vanilla {@code PROTECTION} enchantment. Each level contributes 1.5 %.
	 */
	public static double getEnchantmentGenericBonus(ItemStack item) {
		if (!isArmorItem(item)) return 0;
		return enchantmentLevel(item, "protection") * 0.015;
	}

	/**
	 * Extra projectile damage reduction from vanilla {@code PROTECTION} and {@code PROJECTILE_PROTECTION} enchantments.
	 * Protection gives 1.5 %, Projectile Protection gives 2 % per level.
	 */
	public static double getEnchantmentProjectileBonus(ItemStack item) {
		if (!isArmorItem(item)) return 0;
		int prot     = enchantmentLevel(item, "protection");
		int projProt = enchantmentLevel(item, "projectile_protection");
		return prot * 0.015 + projProt * 0.02;
	}

	/**
	 * Extra fire-damage/tick reduction from vanilla {@code FIRE_PROTECTION} enchantment. Each level contributes 2 %.
	 */
	public static double getEnchantmentFireBonus(ItemStack item) {
		if (!isArmorItem(item)) return 0;
		return enchantmentLevel(item, "fire_protection") * 0.02;
	}

	/**
	 * Extra explosion damage reduction from vanilla {@code PROTECTION} and {@code BLAST_PROTECTION} enchantments.
	 */
	public static double getEnchantmentBlastBonus(ItemStack item) {
		if (!isArmorItem(item)) return 0;
		int prot  = enchantmentLevel(item, "protection");
		int blast = enchantmentLevel(item, "blast_protection");
		return prot * 0.015 + blast * 0.025;
	}

	/**
	 * Vanilla enchantment level by namespaced key. Looked up by key rather than through a static constant because
	 * the constants were renamed between the 1.16.5 compile floor ({@code PROTECTION_ENVIRONMENTAL}) and 1.21
	 * ({@code PROTECTION}) while {@code Enchantment.getByKey} exists on both — and, unlike XSeries' registry scan,
	 * it degrades to level 0 off-server (unit tests) instead of failing class initialisation.
	 */
	private static int enchantmentLevel(ItemStack item, String key) {
		Enchantment enchantment = Enchantment.getByKey(NamespacedKey.minecraft(key));
		return enchantment == null ? 0 : item.getEnchantmentLevel(enchantment);
	}

	/**
	 * Wraps a vanilla (or unregistered) armor ItemStack as a <em>temporary</em> Wearable. The returned instance is
	 * never added to the main registry.
	 *
	 * <p>Base reduction is derived from the material tier. Traits are empty - only vanilla
	 * enchantment bonuses (resolved separately by {@code WearableService}) apply.
	 *
	 * @param item the worn armor piece
	 *
	 * @return a temporary Wearable, or {@code null} if the item is not an armor piece
	 */
	@Nullable
	public static Wearable fromItemStack(ItemStack item) {
		if (!isArmorItem(item)) return null;

		Color    leatherColor = null;
		ItemMeta itemMeta     = item.getItemMeta();

		if (isLeatherArmor(item.getType()) && itemMeta instanceof LeatherArmorMeta leatherMeta) {
			leatherColor = leatherMeta.getColor();
		}

		String displayName = (item.hasItemMeta() && Objects.requireNonNull(itemMeta).hasDisplayName()) ?
		                     itemMeta.getDisplayName() :
		                     ChatUtil.color("&7" + item.getType().name().replace("_", " ").toLowerCase());

		return Wearable.builder()
		               .material(item.getType())
		               .name(displayName)
		               .wearableKey("__vanilla__" + item.getType().name())
		               .baseDamageReduction(vanillaMaterialReduction(item.getType()))
		               .traits(Collections.emptyMap())
		               .temporary(true)
		               .leatherColor(leatherColor)
		               .build();
	}

	/**
	 * Returns whether the given ItemStack carries a registered-wearable NBT stamp.
	 */
	public static boolean isRegisteredWearable(@Nullable ItemStack item) {
		if (item == null || item.getType().isAir()) return false;
		return new ItemBuilder(item).hasNBTTag(NBT_KEY);
	}

	/**
	 * Reads the wearable registry key embedded in an ItemStack's NBT.
	 *
	 * @return the registry key, or {@code null} if the item has no such tag
	 */
	@Nullable
	public static String getWearableKey(@Nullable ItemStack item) {
		if (!isRegisteredWearable(item)) return null;
		return new ItemBuilder(item).getStringTagData(NBT_KEY);
	}

	/**
	 * Returns true if the ItemStack is a non-null, non-air piece of armor.
	 */
	public static boolean isArmorItem(@Nullable ItemStack item) {
		if (item == null || item.getType().isAir()) return false;
		return isArmorMaterial(item.getType());
	}

	/**
	 * Returns true if the given Material is an armor piece.
	 */
	public static boolean isArmorMaterial(Material material) {
		String name = material.name();
		return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") ||
		       name.endsWith("_BOOTS") || name.equals("TURTLE_HELMET");
	}

	/**
	 * Returns true if the material is a leather armor piece (supports dye colors).
	 */
	public static boolean isLeatherArmor(Material material) {
		return material.name().startsWith("LEATHER_");
	}

	/**
	 * The armour slot {@code material} occupies — {@code Attributes:} are stamped scoped to this slot
	 * (gate {@code HL}, §2) rather than {@code Weapon}'s fixed {@code HAND}. Every material that reaches here
	 * has already passed {@link #isArmorMaterial(Material)} (the loader skips the entry otherwise), so the
	 * {@code HEAD} fallback below is unreachable in practice, not a silent misclassification.
	 */
	public static EquipmentSlot armorSlot(Material material) {
		String name = material.name();
		if (name.endsWith("_CHESTPLATE") || name.equals("ELYTRA")) return EquipmentSlot.CHEST;
		if (name.endsWith("_LEGGINGS")) return EquipmentSlot.LEGS;
		if (name.endsWith("_BOOTS")) return EquipmentSlot.FEET;
		return EquipmentSlot.HEAD;
	}


	/**
	 * Per-piece base damage reduction by vanilla material tier. These values represent a modest contribution - vanilla
	 * enchantments and custom traits build on top of them.
	 */
	private static double vanillaMaterialReduction(Material material) {
		String name = material.name();
		if (name.startsWith("LEATHER_")) return 0.04;
		if (name.startsWith("CHAINMAIL_")) return 0.06;
		if (name.startsWith("GOLDEN_")) return 0.06;
		if (name.startsWith("IRON_")) return 0.09;
		if (name.startsWith("DIAMOND_")) return 0.13;
		if (name.startsWith("NETHERITE_")) return 0.15;
		return 0.03; // TURTLE_HELMET or unknown
	}

	/**
	 * Returns the permission node for this wearable, derived from its registry key.
	 *
	 * @return {@code "bartizan.wearables.<wearableKey>"}, or {@code null} for a temporary or external wearable
	 *         (an external key is never registered with Bukkit — {@code WearableEquipListener} treats a
	 *         {@code null} permission as "no gate", so an unregistered node never silently blocks equipping)
	 */
	public String getPermission() {
		if (temporary || external || wearableKey == null) return null;
		return "bartizan.wearables." + wearableKey;
	}

	/** The trait keys (lower-case) this wearable carries a non-zero level for. */
	public Set<String> traits() {
		return traits == null ? Collections.emptySet() : traits.keySet();
	}

	/** The level of {@code key} on this wearable, or {@code 0} if it does not carry that trait. */
	public int traitLevel(String key) {
		return traits == null ? 0 : traits.getOrDefault(key, 0);
	}

	/**
	 * The configured max level for {@code key} in {@link #TRAIT_TABLE}, or {@code 0} for an unknown trait — the cap
	 * a trait-summing service (e.g. {@code WearableService#traitLevel}) applies per piece and to the total when
	 * summing a trait across a full set of armor (e.g. {@code sealed}, which several pieces could otherwise stack
	 * past its intended ceiling).
	 */
	public static int traitMaxLevel(String key) {
		double[] definition = TRAIT_TABLE.get(key);
		return definition == null ? 0 : (int) definition[0];
	}

	/** Arbitrary extra data parsed from {@code Extra_Tags:} - see the field javadoc above. Never {@code null}. */
	public Map<String, Object> extraTags() {
		return extraTags == null ? Collections.emptyMap() : extraTags;
	}

	/**
	 * Builds an ItemStack for this registered Wearable. The item is stamped with:
	 * <ul>
	 *   <li>{@link #NBT_KEY} → {@link #wearableKey}</li>
	 *   <li>Top-level scalar {@link #extraTags} entries, stamped as-is</li>
	 * </ul>
	 * Leather armor additionally has its dye color applied when {@link #leatherColor} is set.
	 *
	 * <p>BZ-WE-05: no longer also stamps a {@code wr_base}/per-trait {@code wt_<traitKey>} snapshot - every
	 * consumer ({@code WearableItemSerializer}, {@code WearableRefresher}, {@code BartizanItemPredicates}) already
	 * resolves traits and base reduction live from the registry by {@link #NBT_KEY} alone, so that snapshot was
	 * write-only data nothing ever read back, silently going stale the moment {@code wearables.yml} changed.
	 */
	public ItemStack buildItem() {
		return buildItem(null);
	}

	public ItemStack buildItem(@Nullable Player player) {
		ItemBuilder builder = new ItemBuilder(material);
		builder.setDisplayName(resolvePlaceholder(player, name));

		List<String> resolvedLore = resolvePlaceholder(player, lore);
		if (resolvedLore != null && !resolvedLore.isEmpty()) builder.setLore(resolvedLore);

		if (customModelData > 0) {
			builder.setCustomModelData(customModelData);
		}

		// Stamp the registry key - every consumer resolves traits/base reduction live from the registry by this.
		builder.addTag(NBT_KEY, wearableKey);

		// Apply leather dye color
		if (leatherColor != null && isLeatherArmor(material)) {
			if (builder.build().getItemMeta() instanceof LeatherArmorMeta leatherMeta) {
				leatherMeta.setColor(leatherColor);
				builder.setItemMeta(leatherMeta);
			}
		}

		// Stamp top-level scalar extra tags (fuel/thrust/glide scalars, …); nested maps (e.g. Sounds:) are not
		// stamped - readable only via extraTags() at runtime.
		if (extraTags != null) {
			for (Map.Entry<String, Object> entry : extraTags.entrySet()) {
				Object value = entry.getValue();

				if (value instanceof String stringValue) {
					builder.addTag(entry.getKey(), stringValue);
				} else if (value instanceof Integer intValue) {
					builder.addTag(entry.getKey(), (int) intValue);
				} else if (value instanceof Double doubleValue) {
					builder.addTag(entry.getKey(), (double) doubleValue);
				}
			}
		}

		ItemStack item = builder.build();
		stampAttributes(item);
		return item;
	}

	/**
	 * Stamps {@link #attributes} together with the armour points {@link #material} has by itself. Once an item carries
	 * any modifier the server stops applying the material's own, so they are written along.
	 *
	 * <p>Two rules of real servers shape this. All default modifiers of one piece share one id, and Spigot refuses a
	 * second modifier with an id already on the item, so each gets an id of its own from {@link AttributeModifiers}.
	 * And Paper 1.21 drops a modifier set that equals the material's own, so both parts go on in one step.
	 */
	void stampAttributes(ItemStack item) {
		if (attributes.isEmpty()) return;

		List<HandlingData.AttributeEntry> entries = new ArrayList<>(attributes);
		entries.addAll(vanillaArmour(material));
		AttributeModifiers.apply(item, entries, armorSlot(material), "attr_" + wearableKey);
	}

	// Material#getDefaultAttributeModifiers(EquipmentSlot) is newer than the compile floor (1.16.5), so it is reached
	// reflectively and is null on an older server; vanillaArmourTable stands in for it there.
	private static final Method DEFAULT_ATTRIBUTE_MODIFIERS = lookupDefaultAttributeModifiers();

	@Nullable
	private static Method lookupDefaultAttributeModifiers() {
		try {
			return Material.class.getMethod("getDefaultAttributeModifiers", EquipmentSlot.class);
		} catch (NoSuchMethodException absent) {
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private static List<HandlingData.AttributeEntry> vanillaArmour(Material material) {
		if (DEFAULT_ATTRIBUTE_MODIFIERS == null) return vanillaArmourTable(material);
		try {
			return entriesOf((Multimap<Attribute, AttributeModifier>) DEFAULT_ATTRIBUTE_MODIFIERS.invoke(
					material, armorSlot(material)));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Material#getDefaultAttributeModifiers is present but not invokable", e);
		}
	}

	/** The amounts only, without the shared id; zeros (a leather piece's toughness) are left out. */
	static List<HandlingData.AttributeEntry> entriesOf(Multimap<Attribute, AttributeModifier> defaults) {
		List<HandlingData.AttributeEntry> entries = new ArrayList<>();
		defaults.forEach((attribute, modifier) -> {
			if (modifier.getAmount() == 0) return;
			entries.add(new HandlingData.AttributeEntry(attribute, modifier.getOperation(), modifier.getAmount()));
		});
		return entries;
	}

	/** Vanilla's armour values, unchanged since netherite came in 1.16. Empty for anything that is not armour. */
	static List<HandlingData.AttributeEntry> vanillaArmourTable(Material material) {
		String name  = material.name();
		int    piece = List.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS").indexOf(name.substring(name.indexOf('_') + 1));
		if (piece < 0) return List.of();

		String   tier   = name.substring(0, name.indexOf('_'));
		double[] points = switch (tier) {
			case "LEATHER" -> new double[]{1, 3, 2, 1};
			case "GOLDEN" -> new double[]{2, 5, 3, 1};
			case "CHAINMAIL" -> new double[]{2, 5, 4, 1};
			case "IRON" -> new double[]{2, 6, 5, 2};
			case "DIAMOND", "NETHERITE" -> new double[]{3, 8, 6, 3};
			case "TURTLE" -> new double[]{2, 0, 0, 0};
			default -> null;
		};
		if (points == null) return List.of();

		AttributeModifier.Operation       add     = AttributeModifier.Operation.ADD_NUMBER;
		List<HandlingData.AttributeEntry> entries = new ArrayList<>();
		entries.add(new HandlingData.AttributeEntry(Attribute.GENERIC_ARMOR, add, points[piece]));
		if (tier.equals("DIAMOND")) entries.add(new HandlingData.AttributeEntry(Attribute.GENERIC_ARMOR_TOUGHNESS, add, 2));
		if (tier.equals("NETHERITE")) {
			entries.add(new HandlingData.AttributeEntry(Attribute.GENERIC_ARMOR_TOUGHNESS, add, 3));
			entries.add(new HandlingData.AttributeEntry(Attribute.GENERIC_KNOCKBACK_RESISTANCE, add, 0.1));
		}
		return entries;
	}

	/**
	 * Generic damage reduction for this piece, including the {@code reinforced} trait. Capped at 80 % per single
	 * piece.
	 *
	 * @return fraction in [0.0, 0.80]
	 */
	public double getGenericDamageReduction() {
		return Math.min(baseDamageReduction + traitBonus("reinforced"), 0.80);
	}

	/**
	 * Projectile-specific reduction: generic reduction plus the {@code bulletproof} trait. Capped at 90 % per
	 * piece.
	 *
	 * @return fraction in [0.0, 0.90]
	 */
	public double getProjectileDamageReduction() {
		return Math.min(getGenericDamageReduction() + traitBonus("bulletproof"), 0.90);
	}

	/**
	 * Explosion-specific reduction: generic reduction plus the {@code padded} trait. Capped at 90 % per piece.
	 *
	 * @return fraction in [0.0, 0.90]
	 */
	public double getExplosionDamageReduction() {
		return Math.min(getGenericDamageReduction() + traitBonus("padded"), 0.90);
	}

	/**
	 * Fraction of the critical-hit bonus damage reduced by the {@code toughened} trait.
	 *
	 * @return fraction in [0.0, 1.0]
	 */
	public double getCritBonusReduction() {
		return Math.min(traitBonus("toughened"), 1.0);
	}

	/**
	 * Fraction of applied fire ticks reduced by the {@code fire_resistant} trait.
	 *
	 * @return fraction in [0.0, 1.0]
	 */
	public double getFireTickReduction() {
		return Math.min(traitBonus("fire_resistant"), 1.0);
	}

	/**
	 * Rolls whether the {@code reactive} trait triggers for this hit. Each level contributes an independent 2 %
	 * chance; all levels are accumulated into a single probability check.
	 *
	 * @return true if the incoming damage should be nullified
	 */
	public boolean rollReactive() {
		double chance = traitBonus("reactive");
		return chance > 0 && ThreadLocalRandom.current().nextDouble() < chance;
	}

	private String resolvePlaceholder(@Nullable Player player, @Nullable String text) {
		if (text == null || text.isEmpty() || placeholder == null) return text;
		return placeholder.convert(player, text);
	}

	private List<String> resolvePlaceholder(@Nullable Player player, @Nullable List<String> loreLines) {
		if (loreLines == null || loreLines.isEmpty() || placeholder == null) return loreLines;
		List<String> resolved = new ArrayList<>(loreLines.size());
		for (String line : loreLines) {
			resolved.add(line == null ? null : placeholder.convert(player, line));
		}
		return resolved;
	}

	/**
	 * Returns the total contribution of a specific trait, capped at the trait's max level. Unknown trait keys (not
	 * in {@link #TRAIT_TABLE}) contribute nothing.
	 */
	private double traitBonus(String key) {
		if (traits == null || traits.isEmpty()) return 0;
		Integer level = traits.get(key);
		if (level == null || level <= 0) return 0;
		return traitBonusForLevel(key, level);
	}

	/**
	 * The arithmetic half of {@link #traitBonus(String)} — {@code level * perLevel}, capped at the trait's own
	 * max level — exposed so {@code WearableService} can apply it to a body-wide resolved level (this piece's own
	 * level plus every other worn piece's, plus an active set bonus) instead of only this one piece's level
	 * (weapons-roadmap.md gate {@code HL}, §4).
	 *
	 * @return {@code 0} for an unknown trait key or a non-positive level.
	 */
	public static double traitBonusForLevel(String key, int level) {
		if (level <= 0) return 0;

		double[] definition = TRAIT_TABLE.get(key);
		if (definition == null) return 0;

		int capped = (int) Math.min(level, definition[0]);
		return capped * definition[1];
	}

}
