package org.luckyraven.bartizan.api.ammo;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.item.nbt.NbtBridge;
import org.luckyraven.keystone.util.Placeholder;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@RequiredArgsConstructor
@Getter
public class Ammunition implements Comparable<Ammunition> {

	/**
	 * Canonical NBT tag stamped on every built ammunition ItemStack. Shared with predicates/serializers so no call site
	 * has to hardcode {@code NBT_KEY}.
	 */
	public static final String NBT_KEY = "ammo";

	/** Every tag {@link #buildItem} writes, which {@link #migrate} moves out of the old NBTAPI root. */
	private static final List<String> MIGRATED_TAGS = List.of(NBT_KEY);

	private final String       name;
	private final String       displayName;
	private final Material     material;
	private final int          customModelData;
	private       List<String> lore;

	/**
	 * Placeholder resolver injected by {@code AmmunitionAddon} after construction so {@link #buildItem(Player)} can
	 * resolve configured PlaceholderAPI placeholders in the display name and lore.
	 */
	@Setter
	@Nullable
	private Placeholder placeholder;

	public Ammunition(String name, String displayName, Material material, int customModelData, List<String> lore) {
		this.name            = name;
		this.displayName     = displayName;
		this.material        = material;
		this.customModelData = customModelData;
		this.lore            = lore;
	}

	public static boolean isAmmunition(ItemStack item) {
		if (item == null || item.getType().equals(Material.AIR) || item.getAmount() == 0) return false;

		return new ItemBuilder(item).hasNBTTag(NBT_KEY);
	}

	public static Ammunition getHeldAmmunition(AmmunitionCatalog ammunitionManager, ItemStack itemHeld) {
		if (itemHeld == null || itemHeld.getType().equals(Material.AIR) || itemHeld.getAmount() == 0) return null;
		if (!isAmmunition(itemHeld)) return null;

		ItemBuilder itemBuilder    = new ItemBuilder(itemHeld);
		String      ammunitionName = itemBuilder.getStringTagData(NBT_KEY);

		return ammunitionManager.getAmmunition(ammunitionName);
	}

	/**
	 * Whether {@code stack} is this ammunition: its material is this one's and its {@link #NBT_KEY} tag is a String equal
	 * to {@link #getName()}. Identity only, never {@code isSimilar} with a fresh {@link #buildItem}: a stack tagged by
	 * NBTAPI before Keystone 2.0.0 keeps its tag in the old root and is never similar to a fresh one, yet is the same
	 * ammunition. A non-text tag reads as {@code ""} and never matches.
	 */
	public boolean matches(@Nullable ItemStack stack) {
		if (stack == null || stack.getType() != material || stack.getAmount() <= 0) return false;
		return name.equals(new ItemBuilder(stack).getStringTagData(NBT_KEY));
	}

	/**
	 * @return how many rounds of this ammunition {@code inventory}'s storage slots hold - the slots
	 *         {@code containsAtLeast} looks at, so never armour or the off hand
	 */
	public int count(Inventory inventory) {
		int total = 0;
		for (ItemStack stack : inventory.getStorageContents()) {
			if (matches(stack)) total += stack.getAmount();
		}
		return total;
	}

	/**
	 * Takes up to {@code amount} rounds of this ammunition from {@code inventory}'s storage slots in ascending slot
	 * order, as {@code removeItem} did, writing every changed slot back.
	 *
	 * @return how many rounds were taken
	 */
	public int take(Inventory inventory, int amount) {
		ItemStack[] contents = inventory.getStorageContents();
		int         left     = amount;

		for (int slot = 0; slot < contents.length && left > 0; slot++) {
			ItemStack stack = contents[slot];
			if (!matches(stack)) continue;

			int taken = Math.min(left, stack.getAmount());
			left -= taken;
			if (taken == stack.getAmount()) {
				inventory.setItem(slot, null);
			} else {
				stack.setAmount(stack.getAmount() - taken);
				inventory.setItem(slot, stack);
			}
		}
		return amount - left;
	}

	/**
	 * Moves the {@link #NBT_KEY} tag of every storage stack that {@link #matches} this ammunition out of the old
	 * NBTAPI root into native storage, so old and new stacks merge again, and writes back the slots that changed. Only
	 * stacks proved to be this ammunition are touched: {@code ammo} is a generic name another plugin may use.
	 */
	public void migrate(Inventory inventory) {
		ItemStack[] contents = inventory.getStorageContents();

		for (int slot = 0; slot < contents.length; slot++) {
			ItemStack stack = contents[slot];
			if (matches(stack) && NbtBridge.accessor().migrate(stack, MIGRATED_TAGS)) {
				inventory.setItem(slot, stack);
			}
		}
	}

	@Override
	public int compareTo(@NotNull Ammunition other) {
		int result;

		// Compare by ammo internal name (identity)
		result = this.name.compareToIgnoreCase(other.name);
		if (result != 0) return result;

		// Compare by material
		result = this.material.compareTo(other.material);

		return result;
	}


	public ItemStack buildItem() {
		return buildItem(null, 1);
	}

	public ItemStack buildItem(int amount) {
		return buildItem(null, amount);
	}

	public ItemStack buildItem(@Nullable Player player) {
		return buildItem(player, 1);
	}

	public ItemStack buildItem(@Nullable Player player, int amount) {
		ItemBuilder builder = new ItemBuilder(material);

		builder.setDisplayName(resolvePlaceholder(player, displayName)).setLore(resolvePlaceholder(player, lore));
		builder.setAmount(amount);

		if (customModelData > 0) {
			builder.setCustomModelData(customModelData);
		}

		builder.addTag(NBT_KEY, name);

		return builder.build();
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;

		Ammunition that = (Ammunition) o;

		return Objects.equals(name, that.name) && material == that.material;
	}

	@Override
	public String toString() {
		return String.format("Ammunition{ammo='%s',name='%s',material='%s'}", name, displayName, material.toString());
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

}
