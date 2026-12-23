package org.luckyraven.bartizan.support;

import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * An Interaction entity as the plugin sees it: the 1.16.5 API has no class or {@link EntityType} constant for it, so
 * only the type's name tells it apart.
 */
public final class InteractionFixture {

	private InteractionFixture() {
	}

	public static Entity interaction() {
		return asInteraction(mock(Entity.class));
	}

	public static <T extends Entity> T asInteraction(T entity) {
		EntityType type = mock(EntityType.class);
		when(type.name()).thenReturn("INTERACTION");
		when(entity.getType()).thenReturn(type);
		return entity;
	}

}
