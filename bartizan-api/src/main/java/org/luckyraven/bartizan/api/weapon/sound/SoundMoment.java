package org.luckyraven.bartizan.api.weapon.sound;

import java.util.Locale;
import java.util.Optional;

/** The moments a weapon has a sound for. The names are the keys of a {@code Sound:} block. */
public enum SoundMoment {

	SHOT("Shot"),
	/** The metal of the gun after a shot; only the shooter hears it. */
	ACTION("Action"),
	MIDDLE("Middle"),
	FAR("Far"),
	/** One echo when the firing stops. */
	TAIL("Tail"),
	/** A bullet flies past somebody. */
	PASS("Pass"),
	IMPACT("Impact"),
	HIT("Hit"),
	CRITICAL("Critical"),
	HEAD("Head"),
	ARMOR_BREAK("Armor_Break"),
	KILL("Kill"),
	EMPTY("Empty"),
	LOW_AMMO("Low_Ammo"),
	LAST_ROUND("Last_Round"),
	RELOAD_START("Reload_Start"),
	RELOAD_INSERT("Reload_Insert"),
	RELOAD_END("Reload_End"),
	AIM_IN("Aim_In"),
	AIM_OUT("Aim_Out"),
	MODE("Mode"),
	EQUIP("Equip"),
	EXPLODE("Explode"),
	EXPLODE_FAR("Explode_Far");

	private final String key;

	SoundMoment(String key) {
		this.key = key;
	}

	public static Optional<SoundMoment> fromKey(String key) {
		String wanted = key.trim().toLowerCase(Locale.ROOT);
		for (SoundMoment moment : values()) {
			if (moment.key.toLowerCase(Locale.ROOT).equals(wanted)) return Optional.of(moment);
		}
		return Optional.empty();
	}

	public String getKey() {
		return key;
	}

}
