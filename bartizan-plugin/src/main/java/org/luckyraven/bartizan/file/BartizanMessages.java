package org.luckyraven.bartizan.file;

import org.bukkit.configuration.file.YamlConfiguration;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.keystone.message.MessageProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * Bartizan's message catalogue — same shape as Gangland's {@code Messages} enum (bartizan.md §1.5), backed by
 * Keystone's {@link MessageProvider} through {@link org.luckyraven.keystone.persistence.message.LanguageLoader}.
 * Started at 18 entries (4 prefixes + 14 content members, bartizan.md §1.5's exhaustive list); gate {@code HD}
 * added {@link #PLAYER_NOT_FOUND} and {@link #GAVE_WEAPON} for {@code /bartizan weapon give <player> <weapon>}'s
 * new target-player feedback.
 */
public enum BartizanMessages {

	// prefixes
	PREFIX("Normal.Prefix", Type.OTHER),
	COMMAND_PREFIX("Commands.Prefix", Type.OTHER),
	ERROR_PREFIX("Errors.Prefix", Type.OTHER),
	INFORMATION_PREFIX("Information.Prefix", Type.OTHER),

	// commands - argument framework
	ARGUMENTS_MISSING("Commands.Syntax.Missing_Arguments", Type.COMMAND),
	MUST_BE_NUMBERS("Errors.Must_Be_Numbers", Type.ERROR),
	PLAYER_NOT_FOUND("Errors.Player_Not_Found", Type.ERROR),

	// commands - weapon
	RECEIVED_WEAPON("Commands.Weapon.Received", Type.COMMAND),
	GAVE_WEAPON("Commands.Weapon.Gave", Type.COMMAND),
	INVALID_WEAPON("Errors.Not_Valid_Weapon", Type.ERROR),
	WEAPON_LIST_HEADER("Commands.Weapon.List_Header", Type.COMMAND),
	WEAPON_STAT_LINE("Commands.Weapon.Stat_Line", Type.OTHER),
	WEAPON_FROM_CLASS("Commands.Weapon.From_Class", Type.OTHER),
	WEAPON_TIME_TO_KILL("Commands.Weapon.Time_To_Kill", Type.OTHER),
	WEAPON_ONE_HIT("Commands.Weapon.One_Hit", Type.OTHER),
	WEAPON_ONE_HIT_ARMOUR("Commands.Weapon.One_Hit_Armour", Type.OTHER),
	RELOAD_MORE_PROBLEMS("Commands.Reload.More_Problems", Type.OTHER),
	TRACKING_RANGE("Console.Tracking_Range", Type.OTHER),
	SKIN_APPLIED("Commands.Weapon.Skin_Applied", Type.COMMAND),
	SKIN_UNKNOWN("Errors.Not_Valid_Skin", Type.ERROR),

	// commands - ammo
	RECEIVED_AMMO("Commands.Ammo.Received", Type.COMMAND),
	INVALID_AMMO("Errors.Not_Valid_Ammo", Type.ERROR),
	AMMO_LIST_HEADER("Commands.Ammo.List_Header", Type.COMMAND),

	// attachments
	RECEIVED_ATTACHMENT("Commands.Attachment.Received", Type.COMMAND),
	GAVE_ATTACHMENT("Commands.Attachment.Gave", Type.COMMAND),
	ATTACHMENT_LIST_HEADER("Commands.Attachment.List_Header", Type.COMMAND),
	INVALID_ATTACHMENT("Errors.Not_Valid_Attachment", Type.ERROR),
	ATTACHMENT_ON("Attachments.Put_On", Type.COMMAND),
	ATTACHMENT_OFF("Attachments.Taken_Off", Type.COMMAND),
	ATTACHMENT_NOT_A_GUN("Attachments.Not_A_Gun", Type.ERROR),
	ATTACHMENT_WRONG_GUN("Attachments.Wrong_Gun", Type.ERROR),
	ATTACHMENT_PLACE_TAKEN("Attachments.Place_Taken", Type.ERROR),
	ATTACHMENT_RELOADING("Attachments.Reloading", Type.ERROR),
	ATTACHMENT_CREATIVE("Attachments.Creative", Type.ERROR),
	ATTACHMENT_NO_ROOM("Attachments.No_Room", Type.ERROR),
	ATTACHMENT_NOT_THERE("Attachments.Not_There", Type.ERROR),
	ATTACHMENT_PAGE_TITLE("Attachments.Page.Title", Type.OTHER),
	ATTACHMENT_PAGE_TAKE_OFF("Attachments.Page.Take_Off", Type.OTHER),
	ATTACHMENT_PAGE_FREE("Attachments.Page.Free", Type.OTHER),
	ATTACHMENT_PAGE_MISSING("Attachments.Page.Missing", Type.OTHER),
	ATTACHMENT_PAGE_MISSING_NOTE("Attachments.Page.Missing_Note", Type.OTHER),
	ATTACHMENT_MUZZLE("Attachments.Places.Muzzle", Type.OTHER),
	ATTACHMENT_SIGHT("Attachments.Places.Sight", Type.OTHER),
	ATTACHMENT_GRIP("Attachments.Places.Grip", Type.OTHER),
	ATTACHMENT_MAGAZINE("Attachments.Places.Magazine", Type.OTHER),

	// commands - wearable
	WEARABLE_GAVE("Commands.Wearable.Gave", Type.COMMAND),
	WEARABLE_LIST_HEADER("Commands.Wearable.List_Header", Type.COMMAND),
	WEARABLE_INVALID("Errors.Wearable.Invalid", Type.ERROR),
	WEARABLE_NOT_REGISTERED("Errors.Wearable.Not_Registered", Type.ERROR),
	WEARABLE_NOT_WEARABLE("Errors.Wearable.Not_Wearable", Type.ERROR),
	WEARABLE_EQUIP_DENIED("Errors.Wearable.Equip_Denied", Type.ERROR),

	// commands - stats
	NO_STATS("Errors.No_Stats", Type.ERROR),

	// commands - import (gate HM)
	IMPORT_NOT_FOUND("Errors.Import.Not_Found", Type.ERROR),
	IMPORT_DONE("Commands.Import.Done", Type.COMMAND),

	// the lines on a gun item
	GUN_DAMAGE("Gun_Item.Damage", Type.OTHER),
	GUN_PELLETS("Gun_Item.Pellets", Type.OTHER),
	GUN_HITS("Gun_Item.Hits", Type.OTHER),
	GUN_ONE_HIT("Gun_Item.One_Hit", Type.OTHER),
	GUN_FIRE_RATE("Gun_Item.Fire_Rate", Type.OTHER),
	GUN_BURST("Gun_Item.Burst", Type.OTHER),
	GUN_RANGE("Gun_Item.Range", Type.OTHER),
	GUN_ACCURACY("Gun_Item.Accuracy", Type.OTHER),
	GUN_AIMED("Gun_Item.Aimed", Type.OTHER),
	GUN_CONTROL("Gun_Item.Control", Type.OTHER),
	GUN_MOBILITY("Gun_Item.Mobility", Type.OTHER),
	GUN_MAGAZINE("Gun_Item.Magazine", Type.OTHER),
	GUN_MAGAZINE_ONE_BY_ONE("Gun_Item.Magazine_One_By_One", Type.OTHER),

	// death
	DEAD_USING_WEAPON("Death.Weapon", Type.OTHER, true),
	;

	private static MessageProvider provider;

	private final String path;
	private final Type   type;

	private boolean isList;

	BartizanMessages(String path, Type type) {
		this.path   = path;
		this.type   = type;
		this.isList = false;
	}

	BartizanMessages(String path, Type type, boolean isList) {
		this(path, type);
		this.isList = isList;
	}

	/**
	 * Single static seam wired once at startup by {@code FilesConfig.languageLoader(...)}. The provider is a proper
	 * bean, so other code paths that want typed access can inject {@link MessageProvider} directly instead of going
	 * through the enum.
	 */
	public static void init(MessageProvider messageProvider) {
		provider = messageProvider;
	}

	/**
	 * Walks every declared enum entry and returns the paths that are absent from {@code yaml}. Wired as the
	 * {@code missingKeys} hook on {@code LanguageLoader} so a typo'd/missing key is surfaced by name at startup.
	 */
	public static List<String> findMissingPaths(YamlConfiguration yaml) {
		List<String> missing = new ArrayList<>();

		for (BartizanMessages entry : values()) {
			if (!yaml.contains(entry.path)) missing.add(entry.path);
		}

		return missing;
	}

	@Override
	public String toString() {
		return toString(type);
	}

	public String toString(Type type) {
		String data;

		if (isList) data = convertFromList(provider.getStringList(path));
		else data = provider.getString(path);

		if (data == null) return "<missing: " + path + ">";

		return getValue(type, data);
	}

	public List<String> toStringList() {
		List<String> list = provider.getStringList(path);

		list.replaceAll(data -> getValue(type, data));

		return list;
	}

	private String getValue(Type type, String data) {
		String value;

		switch (type) {
			case PREFIX -> value = BartizanChatUtil.prefixMessage(data);
			case COMMAND -> value = BartizanChatUtil.commandMessage(data);
			case ERROR -> value = BartizanChatUtil.errorMessage(data);
			case INFORMATION -> value = BartizanChatUtil.informationMessage(data);
			case OTHER -> value = BartizanChatUtil.color(data);
			default -> value = data;
		}

		return value;
	}

	private String convertFromList(List<String> data) {
		StringBuilder builder = new StringBuilder();

		for (int i = 0; i < data.size(); i++) {
			builder.append(data.get(i));

			if (i < data.size() - 1) builder.append("\n");
		}

		return builder.toString();
	}

	public enum Type {

		PREFIX,
		COMMAND,
		ERROR,
		INFORMATION,
		OTHER,
		NO_CHANGE

	}

}
