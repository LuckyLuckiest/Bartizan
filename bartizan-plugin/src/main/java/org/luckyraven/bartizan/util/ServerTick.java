package org.luckyraven.bartizan.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** The number of the current server tick. Spigot has no method for it, so this counts for itself. */
public final class ServerTick {

	private static long now;

	private ServerTick() {
	}

	public static void start(JavaPlugin plugin) {
		Bukkit.getScheduler().runTaskTimer(plugin, () -> now++, 1L, 1L);
	}

	public static long now() {
		return now;
	}

	/** For tests, which have no server that ticks. */
	public static void advance(long ticks) {
		now += ticks;
	}

}
