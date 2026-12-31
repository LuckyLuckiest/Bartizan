package org.luckyraven.bartizan.attachment;

import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Where an attachment sits on a gun. One gun holds one attachment for each place. */
public enum AttachmentPlace {

	MUZZLE,
	SIGHT,
	GRIP,
	MAGAZINE;

	private final NamespacedKey tag = Objects.requireNonNull(NamespacedKey.fromString("bartizan:" + key()));

	/** The word in the files. */
	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	NamespacedKey tag() {
		return tag;
	}

	public static Optional<AttachmentPlace> of(@Nullable String text) {
		for (AttachmentPlace place : values()) if (place.name().equalsIgnoreCase(text)) return Optional.of(place);
		return Optional.empty();
	}

}
