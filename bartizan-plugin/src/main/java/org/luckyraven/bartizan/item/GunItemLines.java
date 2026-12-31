package org.luckyraven.bartizan.item;

import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.dto.SpreadData;
import org.luckyraven.bartizan.api.weapon.reload.ReloadType;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.bartizan.file.BartizanMessages;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** The lines Bartizan writes under the own lore of a gun: six bars, the magazine and what is attached. */
public final class GunItemLines {

	/** Our lines as written, kept on the item: the next write finds them by it, other plugins' lines stay. */
	public static final NamespacedKey LINES = NamespacedKey.fromString("bartizan:lines");

	private static final int    MARKS         = 20;
	private static final double PLAYER_HEALTH = 20;

	private GunItemLines() {
	}

	/** Called for every built and every used gun item. Touches the item only when our lines changed or are gone. */
	public static void writeLines(GunWeapon gun, @Nullable ItemStack item) {
		ItemMeta meta = item == null ? null : item.getItemMeta();
		if (meta == null) return;

		PersistentDataContainer data   = meta.getPersistentDataContainer();
		List<String>            lines  = lines(gun);
		String                  text   = String.join("\n", lines);
		String                  before = data.get(LINES, PersistentDataType.STRING);

		List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
		// another plugin may have set the lore new, so the note alone is not enough
		if (text.equals(before) && (lines.isEmpty() || contains(lore, lines.get(lines.size() - 1)))) return;

		int start = takeOut(lore, before);
		// old bars another plugin put back no longer match the note
		for (int at = lore.size() - 1; at >= 0; at--) {
			if (!ChatColor.stripColor(lore.get(at)).startsWith("|".repeat(MARKS))) continue;
			lore.remove(at);
			if (at < start) start--;
		}
		lore.addAll(start, lines);
		meta.setLore(lore);
		data.set(LINES, PersistentDataType.STRING, text);
		item.setItemMeta(meta);
	}

	private static boolean contains(List<String> lore, String line) {
		String plain = ChatColor.stripColor(line);
		return lore.stream().map(ChatColor::stripColor).anyMatch(plain::equals);
	}

	/** Removes the lines of the last write and returns where they began; the end of the lore when there are none. */
	private static int takeOut(List<String> lore, @Nullable String before) {
		if (before == null || before.isEmpty()) return lore.size();

		String[] old   = before.split("\n");
		int      start = lore.size();
		// one by one and upwards, because another plugin may have written between them
		for (int i = old.length - 1; i >= 0; i--) {
			for (int at = start - 1; at >= 0; at--) {
				if (!ChatColor.stripColor(old[i]).equals(ChatColor.stripColor(lore.get(at)))) continue;
				lore.remove(at);
				start = at;
				break;
			}
		}
		return start;
	}

	private static List<String> lines(GunWeapon gun) {
		GunStats stats    = gun.getStats();
		double   damage   = stats.get(GunStat.DAMAGE);
		int      pellets  = gun.getProjectileData().getPellets();
		double   fireRate = stats.get(GunStat.FIRE_RATE);
		double   range    = stats.get(GunStat.RANGE);

		boolean    burst     = gun.getCurrentSelectiveFire() == SelectiveFire.BURST;
		int        rounds    = gun.roundsPerPull();
		boolean    aims      = stats.get(GunStat.ZOOM) > 0;
		SpreadData spread    = gun.getSpreadData();
		double     degrees   = spread == null ? 0 : aims ? spread.getAiming() : spread.getStanding();
		double     accuracy  = score(100 / (1 + degrees * stats.get(GunStat.SPREAD)));
		// at least 2 rounds a second count, or a slow gun with a hard kick would look calm
		double     control   = score(100 - 10 * stats.get(GunStat.RECOIL) * Math.max(2, fireRate / 60));
		double     mobility  = score(100 - 2.5 * (100 - stats.get(GunStat.MOVE_SPEED)));
		boolean    oneByOne  = gun.getReloadData() != null && gun.getReloadData().getType() != ReloadType.INSTANT;

		String damageText = pellets == 1 ? number(damage) : BartizanMessages.GUN_PELLETS.toString()
				.replace("%damage%", number(damage))
				.replace("%pellets%", String.valueOf(pellets));
		String rateText = !burst ? whole(fireRate) : BartizanMessages.GUN_BURST.toString()
				.replace("%rate%", whole(fireRate))
				.replace("%burst%", String.valueOf(rounds));

		List<String> lines = new ArrayList<>();
		// the square root keeps the bars of small bullets readable
		lines.add(bar(BartizanMessages.GUN_DAMAGE, 100 * Math.sqrt(damage * pellets / PLAYER_HEALTH))
				          .replace("%damage%", damageText)
				          .replace("%hits%", hits(damage * pellets)));
		// a burst is followed by a pause of two rounds
		lines.add(bar(BartizanMessages.GUN_FIRE_RATE, 100 * fireRate / 1200 * (burst ? rounds / (rounds + 2.0) : 1))
				          .replace("%rate%", rateText));
		lines.add(bar(BartizanMessages.GUN_RANGE, 100 * range / 120)
				          .replace("%range%", whole(range))
				          .replace("%full%", whole(range * gun.getDamageData().getFullShare())));
		lines.add(bar(BartizanMessages.GUN_ACCURACY, accuracy)
				          .replace("%accuracy%", whole(accuracy))
				          .replace("%aimed%", aims ? BartizanMessages.GUN_AIMED.toString() : ""));
		lines.add(bar(BartizanMessages.GUN_CONTROL, control).replace("%control%", whole(control)));
		lines.add(bar(BartizanMessages.GUN_MOBILITY, mobility).replace("%mobility%", whole(mobility)));
		lines.add((oneByOne ? BartizanMessages.GUN_MAGAZINE_ONE_BY_ONE : BartizanMessages.GUN_MAGAZINE).toString()
				          .replace("%magazine%", String.valueOf(gun.getMagazineSize()))
				          .replace("%reload%", number(gun.getReloadSeconds())));

		lines.addAll(gun.getAttachments().lines());

		lines.removeIf(String::isEmpty);
		if (!lines.isEmpty() && gun.getLore() != null && !gun.getLore().isEmpty()) lines.add(0, "");
		return lines;
	}

	/** Body hits up close until a player without armour is down. A gun without damage of its own says nothing. */
	private static String hits(double damage) {
		if (damage <= 0) return "";

		long hits = (long) Math.ceil(PLAYER_HEALTH / damage - 1e-9);
		return hits == 1 ? BartizanMessages.GUN_ONE_HIT.toString()
		                 : BartizanMessages.GUN_HITS.toString().replace("%hits%", String.valueOf(hits));
	}

	private static String bar(BartizanMessages line, double points) {
		int green = (int) Math.max(1, Math.round(score(points) * MARKS / 100));
		return line.toString().replace("%bar%", ChatColor.GREEN + "|".repeat(green) +
		                                        ChatColor.DARK_GRAY + "|".repeat(MARKS - green));
	}

	private static double score(double points) {
		return Math.max(0, Math.min(100, points));
	}

	private static String whole(double value) {
		return String.valueOf(Math.round(value));
	}

	/** 3 and not 3.0, 0.6, 2.25. */
	private static String number(double value) {
		return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

}
