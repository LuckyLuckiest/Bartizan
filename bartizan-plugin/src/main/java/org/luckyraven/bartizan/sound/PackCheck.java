package org.luckyraven.bartizan.sound;

import org.bukkit.entity.Player;
import org.luckyraven.bartizan.file.BartizanSettings;
import org.luckyraven.keystone.sound.ResourcePackTracker;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Who has the gun sounds in a resource pack. When nobody can say it, the answer is no: a pack sound is no guess. */
public final class PackCheck {

	private static final Set<UUID> LOADED = new HashSet<>();

	private PackCheck() {
	}

	@SuppressWarnings("deprecation") // Gangland announces its pack this way
	static boolean hasPack(Player player) {
		if (BartizanSettings.isAnyPackHasSounds()) return LOADED.contains(player.getUniqueId());
		ResourcePackTracker tracker = ResourcePackTracker.active();
		return tracker != null && tracker.hasResourcePack(player);
	}

	public static void loaded(Player player, boolean has) {
		if (has) LOADED.add(player.getUniqueId());
		else LOADED.remove(player.getUniqueId());
	}

}
