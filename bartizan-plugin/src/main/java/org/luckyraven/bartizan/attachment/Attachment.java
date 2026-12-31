package org.luckyraven.bartizan.attachment;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.stats.StatChange;
import org.luckyraven.keystone.item.ItemBuilder;

import java.util.List;
import java.util.Set;

/**
 * One file of the folder {@code attachment}. Every effect is a number in it.
 *
 * @param name the file name in lower case, with {@code _} for a space
 * @param fits names of the guns it can go on
 * @param gunLine the line on the gun, already coloured; empty = no line
 * @param nightVision {@code null} = the gun keeps what it has
 */
public record Attachment(String name, AttachmentPlace place, Set<String> fits, Material material, String displayName,
                         List<String> lore, String gunLine, int customModelData, int gunCustomModelData,
                         List<StatChange> changes, @Nullable Boolean nightVision) {

	/** Keystone tag of a loose attachment; its value is the name. */
	public static final String NBT_KEY = "attachment";

	public Attachment {
		fits    = Set.copyOf(fits);
		lore    = List.copyOf(lore);
		changes = List.copyOf(changes);
	}

	public boolean fits(@Nullable String weaponName) {
		return weaponName != null && fits.contains(weaponName);
	}

	/** A loose attachment, as a player holds it. */
	public ItemStack buildItem() {
		ItemBuilder item = new ItemBuilder(material).setDisplayName(displayName).setLore(lore).addTag(NBT_KEY, name);
		if (customModelData > 0) item.setCustomModelData(customModelData);

		ItemStack built = item.build();
		AttachmentTag.rememberLines(built);
		return built;
	}

}
