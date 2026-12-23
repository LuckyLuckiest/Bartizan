package org.luckyraven.bartizan.util;

import org.bukkit.entity.Entity;

/**
 * Recognises Minecraft's Interaction entity (1.19.4+): an invisible box another plugin puts somewhere to take clicks,
 * for example over a car. It is no object in the world, so a weapon treats it as air. Told apart by its type's name,
 * since the 1.16.5 API has no class for it.
 */
public final class InteractionEntity {

	private InteractionEntity() {
	}

	public static boolean matches(Entity entity) {
		return entity.getType() != null && entity.getType().name().equals("INTERACTION");
	}

}
