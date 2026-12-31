package org.luckyraven.bartizan.item;

import lombok.RequiredArgsConstructor;
import org.bukkit.inventory.ItemStack;
import org.luckyraven.bartizan.attachment.AttachmentAddon;

import java.util.Map;

/** {@code attachment:grip}. */
@RequiredArgsConstructor
public class AttachmentConverter extends ItemAttributes {

	private final AttachmentAddon attachments;

	@Override
	public ItemStack convert(String type, String modifier, Map<String, String> attributes) {
		return attachments.get(modifier).map(attachment -> {
			ItemStack item = attachment.buildItem();
			applyAttributes(item, attributes);
			return item;
		}).orElse(null);
	}
}
