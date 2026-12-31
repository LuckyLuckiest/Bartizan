package org.luckyraven.bartizan.listener;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.sound.GunSounds;
import org.luckyraven.bartizan.util.ServerTick;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Armour that breaks under a bullet")
class GunSoundListenerTest {

	private final GunSounds        sounds   = mock(GunSounds.class);
	private final EffectRunner     runner   = mock(EffectRunner.class);
	private final Player           victim   = mock(Player.class);
	private final Player           shooter  = mock(Player.class);
	private final GunWeapon        gun      = mock(GunWeapon.class);
	private final GunSoundListener listener = new GunSoundListener(runner);

	private void breaks(Material material) {
		when(runner.getSounds()).thenReturn(sounds);
		when(victim.getUniqueId()).thenReturn(UUID.nameUUIDFromBytes(new byte[]{1}));
		ItemStack item = mock(ItemStack.class);
		when(item.getType()).thenReturn(material);
		listener.onArmorBreak(new PlayerItemBreakEvent(victim, item));
	}

	private void hit() {
		WeaponEntityDamageEvent hit = mock(WeaponEntityDamageEvent.class);
		when(hit.getEntity()).thenReturn(victim);
		when(hit.getShooter()).thenReturn(shooter);
		when(hit.getWeapon()).thenReturn(gun);
		listener.onHit(hit);
	}

	@Test
	@DisplayName("is heard: Bukkit tells first that it broke, then we tell of the hit")
	void breakThenHit() {
		breaks(Material.IRON_CHESTPLATE);
		hit();
		verify(sounds).armorBroke(gun, shooter, victim);
	}

	@Test
	@DisplayName("is not heard for a tool, nor for a hit a tick later")
	void otherBreaks() {
		breaks(Material.IRON_PICKAXE);
		hit();
		breaks(Material.IRON_CHESTPLATE);
		ServerTick.advance(1);
		hit();
		verify(sounds, never()).armorBroke(any(), any(), any());
	}

}
