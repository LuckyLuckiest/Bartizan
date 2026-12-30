package org.luckyraven.bartizan.util;

import org.bukkit.ChatColor;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;

import java.util.Collection;
import java.util.Comparator;

/** spigot.yml decides how far away players can be seen, so a gun can hit somebody nobody sees. We can only say it. */
public final class TrackingRange {

	private TrackingRange() {
	}

	/** The line for the gun that reaches farthest, or null when every player in reach can be seen. */
	@Nullable
	public static String line(int seen, Collection<GunWeapon> guns, String template) {
		GunWeapon farthest = guns.stream()
		                         .max(Comparator.comparingDouble(gun -> gun.getStats().get(GunStat.RANGE)))
		                         .orElse(null);
		// 0 or less: the setting could not be read
		if (seen <= 0 || farthest == null) return null;

		int reach = (int) farthest.getStats().get(GunStat.RANGE);
		if (reach <= seen) return null;

		return template.replace("%seen%", String.valueOf(seen))
		               .replace("%gun%", ChatColor.stripColor(
				               ChatColor.translateAlternateColorCodes('&', farthest.getDisplayName())))
		               .replace("%reach%", String.valueOf(reach))
		               // the next full chunk
		               .replace("%set%", String.valueOf((reach + 15) / 16 * 16));
	}
}
