package org.luckyraven.bartizan.api.weapon.sound;

/**
 * One sound of a moment.
 *
 * @param sound a Minecraft sound such as {@code ENTITY_PLAYER_LEVELUP}, or the name a resource pack gives it
 * @param volume 0 to 1
 * @param pitch 0.5 to 2
 * @param after ticks after the moment
 */
public record SoundLayer(String sound, float volume, float pitch, int after) {
}
