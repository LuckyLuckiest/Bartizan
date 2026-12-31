package org.luckyraven.bartizan.api.attachment;

import java.util.List;

/**
 * What hangs on one gun. The item is the only truth: this is only what the gun read from it at its last use.
 *
 * @param names file names in the order muzzle, sight, grip, magazine; names of missing files too
 * @param lines one line for the item for each attachment that works, already coloured
 * @param customModelData look of the gun, 0 = the look it has without attachments
 */
public record GunAttachments(List<String> names, List<String> lines, int customModelData) {

	public static final GunAttachments NONE = new GunAttachments(List.of(), List.of(), 0);

	public GunAttachments {
		names = List.copyOf(names);
		lines = List.copyOf(lines);
	}

}
