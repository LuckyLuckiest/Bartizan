package org.luckyraven.bartizan.item;

import lombok.RequiredArgsConstructor;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.attachment.AttachmentAddon;
import org.luckyraven.bartizan.attachment.AttachmentTag;
import org.luckyraven.keystone.item.ItemKind;
import org.luckyraven.keystone.item.ItemSerializer;

/** The name of a loose attachment. */
@RequiredArgsConstructor
public class AttachmentItemSerializer implements ItemSerializer {

	private final AttachmentAddon attachments;

	@Override
	public ItemKind kind() {
		return BartizanItemKind.ATTACHMENT;
	}

	@Override
	@Nullable
	public String extract(ItemStack stack) {
		return AttachmentTag.nameOf(stack);
	}

	/** Only a tag that names a known attachment: another plugin may use the same tag name. */
	public boolean claims(ItemStack stack) {
		return attachments.get(AttachmentTag.nameOf(stack)).isPresent();
	}
}
