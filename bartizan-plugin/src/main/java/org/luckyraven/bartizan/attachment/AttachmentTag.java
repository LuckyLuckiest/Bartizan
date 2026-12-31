package org.luckyraven.bartizan.attachment;

import lombok.CustomLog;
import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.item.GunItemLines;
import org.luckyraven.keystone.item.ItemBuilder;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The only code that touches the attachment data of an item. A gun carries its attachments itself, in
 * {@code bartizan:attachments}: for every used place the tags of the loose item, its anvil name and the lines of other
 * plugins, so all of that comes back when it is taken off. Enchantments and item flags do not.
 */
@CustomLog
public final class AttachmentTag {

	private static final NamespacedKey ROOT  = key("attachments");
	private static final NamespacedKey NAME  = key("name");
	private static final NamespacedKey EXTRA = key("extra_lore");
	/** On a loose item: the name it was made with. On the gun: the name a player gave it in an anvil. */
	private static final NamespacedKey MADE_AS = key("made_as");
	private static final NamespacedKey RENAMED = key("renamed");

	/** Copies every tag as it is; the method is older than the list types, so where it is missing {@link #TYPES} is all. */
	@Nullable
	private static final Method COPY_TO = copyTo();

	private static final List<PersistentDataType<?, ?>> TYPES = List.of(
			PersistentDataType.STRING, PersistentDataType.INTEGER, PersistentDataType.BYTE, PersistentDataType.LONG,
			PersistentDataType.DOUBLE, PersistentDataType.FLOAT, PersistentDataType.SHORT,
			PersistentDataType.BYTE_ARRAY, PersistentDataType.INTEGER_ARRAY, PersistentDataType.LONG_ARRAY,
			PersistentDataType.TAG_CONTAINER, PersistentDataType.TAG_CONTAINER_ARRAY);

	private AttachmentTag() {
	}

	@Nullable
	private static Method copyTo() {
		try {
			return PersistentDataContainer.class.getMethod("copyTo", PersistentDataContainer.class, boolean.class);
		} catch (NoSuchMethodException old) {
			return null;
		}
	}

	private static NamespacedKey key(String name) {
		return Objects.requireNonNull(NamespacedKey.fromString("bartizan:" + name));
	}

	/** The name of a loose attachment, {@code null} for every other item. */
	@Nullable
	public static String nameOf(@Nullable ItemStack loose) {
		if (loose == null || loose.getType().isAir() || loose.getAmount() < 1) return null;

		String name = new ItemBuilder(loose).getStringTagData(Attachment.NBT_KEY);
		return name == null || name.isEmpty() ? null : name;
	}

	/** What is on this gun, in the order of the places; names of missing files too. */
	public static Map<AttachmentPlace, String> names(@Nullable ItemStack gun) {
		Map<AttachmentPlace, String> names = new EnumMap<>(AttachmentPlace.class);
		ItemMeta                     meta  = gun == null ? null : gun.getItemMeta();
		if (meta == null) return names;

		PersistentDataContainer all = meta.getPersistentDataContainer().get(ROOT, PersistentDataType.TAG_CONTAINER);
		if (all == null) return names;

		for (AttachmentPlace place : AttachmentPlace.values()) {
			PersistentDataContainer one  = all.get(place.tag(), PersistentDataType.TAG_CONTAINER);
			String                  name = one == null ? null : one.get(NAME, PersistentDataType.STRING);
			if (name != null) names.put(place, name);
		}
		return names;
	}

	/** Writes one {@code loose} onto {@code gun}. Its amount does not matter, the caller takes one away. */
	static void put(ItemStack gun, AttachmentPlace place, ItemStack loose) {
		ItemMeta meta = gun.getItemMeta(), from = loose.getItemMeta();
		String   name = nameOf(loose);
		if (meta == null || from == null || name == null) return;

		PersistentDataContainer data = meta.getPersistentDataContainer();
		PersistentDataContainer all  = data.get(ROOT, PersistentDataType.TAG_CONTAINER);
		if (all == null) all = data.getAdapterContext().newPersistentDataContainer();

		PersistentDataContainer one = data.getAdapterContext().newPersistentDataContainer();
		copy(from.getPersistentDataContainer(), one);
		String made = one.get(MADE_AS, PersistentDataType.STRING);
		one.remove(GunItemLines.LINES);
		one.remove(MADE_AS);
		one.set(NAME, PersistentDataType.STRING, name);
		if (made != null && from.hasDisplayName() && !made.equals(ChatColor.stripColor(from.getDisplayName()))) {
			one.set(RENAMED, PersistentDataType.STRING, from.getDisplayName());
		}

		List<String> extra = foreignLines(from);
		if (!extra.isEmpty()) one.set(EXTRA, PersistentDataType.STRING, String.join("\n", extra));

		all.set(place.tag(), PersistentDataType.TAG_CONTAINER, one);
		data.set(ROOT, PersistentDataType.TAG_CONTAINER, all);
		gun.setItemMeta(meta);
	}

	/** The loose item again, with the text of today's file; the gun stays as it is. */
	@Nullable
	static ItemStack peek(@Nullable ItemStack gun, AttachmentPlace place, Attachment attachment) {
		ItemMeta                meta = gun == null ? null : gun.getItemMeta();
		PersistentDataContainer all  = meta == null ? null : meta.getPersistentDataContainer().get(ROOT,
		                                                                                         PersistentDataType.TAG_CONTAINER);
		PersistentDataContainer one  = all == null ? null : all.get(place.tag(), PersistentDataType.TAG_CONTAINER);
		if (one == null || !attachment.name().equals(one.get(NAME, PersistentDataType.STRING))) return null;

		ItemStack loose = attachment.buildItem();
		ItemMeta  to    = loose.getItemMeta();
		if (to == null) return loose;

		PersistentDataContainer data = to.getPersistentDataContainer();
		copy(one, data);
		data.remove(NAME);
		data.remove(EXTRA);
		data.remove(RENAMED);

		String renamed = one.get(RENAMED, PersistentDataType.STRING);
		if (renamed != null) to.setDisplayName(renamed);

		String extra = one.get(EXTRA, PersistentDataType.STRING);
		if (extra != null) {
			List<String> lore = to.hasLore() ? new ArrayList<>(to.getLore()) : new ArrayList<>();
			lore.addAll(Arrays.asList(extra.split("\n")));
			to.setLore(lore);
		}
		loose.setItemMeta(to);
		return loose;
	}

	static void remove(ItemStack gun, AttachmentPlace place) {
		ItemMeta meta = gun.getItemMeta();
		if (meta == null) return;

		PersistentDataContainer data = meta.getPersistentDataContainer();
		PersistentDataContainer all  = data.get(ROOT, PersistentDataType.TAG_CONTAINER);
		if (all == null) return;

		all.remove(place.tag());
		// a gun without attachments must be equal to one that never had any
		if (all.isEmpty()) data.remove(ROOT);
		else data.set(ROOT, PersistentDataType.TAG_CONTAINER, all);
		gun.setItemMeta(meta);
	}

	/** Notes the name and the lines of a new loose item, so that everything else on it is known to be from others. */
	static void rememberText(ItemStack loose) {
		ItemMeta meta = loose.getItemMeta();
		if (meta == null) return;

		PersistentDataContainer data = meta.getPersistentDataContainer();
		data.set(MADE_AS, PersistentDataType.STRING, String.valueOf(ChatColor.stripColor(meta.getDisplayName())));
		if (meta.hasLore()) data.set(GunItemLines.LINES, PersistentDataType.STRING, String.join("\n", meta.getLore()));
		loose.setItemMeta(meta);
	}

	private static List<String> foreignLines(ItemMeta loose) {
		List<String> lines = loose.hasLore() ? new ArrayList<>(loose.getLore()) : new ArrayList<>();
		String       ours  = loose.getPersistentDataContainer().get(GunItemLines.LINES, PersistentDataType.STRING);
		if (ours == null) return lines;

		// without colours, because the server may write the same colour in another way
		for (String line : ours.split("\n")) {
			for (int i = 0; i < lines.size(); i++) {
				if (!ChatColor.stripColor(line).equals(ChatColor.stripColor(lines.get(i)))) continue;
				lines.remove(i);
				break;
			}
		}
		return lines;
	}

	private static void copy(PersistentDataContainer from, PersistentDataContainer to) {
		if (COPY_TO != null) {
			try {
				COPY_TO.invoke(from, to, true);
				return;
			} catch (ReflectiveOperationException exception) {
				log.warn("The tags of an attachment are copied one by one", exception);
			}
		}
		for (NamespacedKey key : from.getKeys()) {
			for (PersistentDataType<?, ?> type : TYPES) {
				if (!from.has(key, type)) continue;
				copy(from, to, key, type);
				break;
			}
		}
	}

	private static <T, Z> void copy(PersistentDataContainer from, PersistentDataContainer to, NamespacedKey key,
	                                PersistentDataType<T, Z> type) {
		to.set(key, type, Objects.requireNonNull(from.get(key, type)));
	}

}
