package org.luckyraven.bartizan.api.weapon.stats;

import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;

/** The kind of a gun. It fills every line the gun file leaves out. */
@Getter
public enum GunClass {

	PISTOL("Pistol"),
	SMG("Smg"),
	RIFLE("Rifle"),
	SNIPER("Sniper"),
	SHOTGUN("Shotgun"),
	MACHINE_GUN("Machine_Gun"),
	LAUNCHER("Launcher");

	private final String key;

	GunClass(String key) {
		this.key = key;
	}

	public static Optional<GunClass> fromKey(String key) {
		return Arrays.stream(values()).filter(kind -> key != null && kind.key.equalsIgnoreCase(key.trim())).findFirst();
	}

}
