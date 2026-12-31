package org.luckyraven.bartizan.item;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.item.ItemKind;
import org.luckyraven.keystone.item.ItemSerializer;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.WeaponTag;
import org.luckyraven.bartizan.attachment.AttachmentTag;

/**
 * Extracts the weapon registry name from the canonical weapon NBT tag written by {@code WeaponConverter}. A gun with
 * attachments answers {@code rifle+compensator+grip}, which no converter knows: a sign, shop or trader never takes it
 * for a plain gun.
 */
public final class WeaponItemSerializer implements ItemSerializer {

	@Override
	public ItemKind kind() {
		return BartizanItemKind.WEAPON;
	}

	@Override
	@Nullable
	public String extract(ItemStack stack) {
		String name = new ItemBuilder(stack).getStringTagData(Weapon.getTagProperName(WeaponTag.WEAPON));
		if (name == null || name.isEmpty()) return name;

		StringBuilder text = new StringBuilder(name);
		AttachmentTag.names(stack).values().forEach(attachment -> text.append('+').append(attachment));
		return text.toString();
	}
}
