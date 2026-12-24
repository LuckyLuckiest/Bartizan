package org.luckyraven.bartizan.weapon;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.support.FakePlayerInventory;
import org.luckyraven.bartizan.api.support.ItemTagFake;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.AmmunitionData;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.keystone.item.nbt.NbtBridge;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Phase H23 (T-20, T-21) for {@code WeaponService.hasAmmunition}, the gate every reload trigger passes first: ammo is
 * found by its {@code ammo} tag and material, so a stack NBTAPI tagged before the upgrade (never {@code isSimilar} to a
 * fresh one) still counts, while foreign stacks and the off hand never do.
 */
@DisplayName("WeaponService.hasAmmunition - by identity (H23)")
class WeaponServiceAmmoIdentityTest {

	private ItemTagFake   tags;
	private WeaponService service;
	private Weapon        weapon;

	@BeforeEach
	void setUp() {
		tags = new ItemTagFake();
		NbtBridge.install(tags);
		service = new WeaponService(mock(WeaponAddon.class)) {
		};

		Ammunition rifle = spy(new Ammunition("rifle_ammo", "&7Rifle", Material.COAL, 0, List.of()));
		doReturn(mock(ItemStack.class)).when(rifle).buildItem(any(), anyInt());
		Ammunition shell = spy(new Ammunition("shell", "&7Shell", Material.IRON_NUGGET, 0, List.of()));
		doReturn(mock(ItemStack.class)).when(shell).buildItem(any(), anyInt());

		weapon = mock(Weapon.class);
		when(weapon.getAmmunitionData()).thenReturn(new AmmunitionData(List.of(shell, rifle), 6, 4, 6));
	}

	@AfterEach
	void tearDown() {
		NbtBridge.reset();
	}

	@Test
	@DisplayName("old and new stacks of a configured type add up to Consume_Rate")
	void oldAndNewStacksCount() {
		ItemStack[] slots = FakePlayerInventory.slots();
		slots[2] = tags.markOld(tags.tag(new ItemStack(Material.COAL, 1), Ammunition.NBT_KEY, "rifle_ammo"));
		slots[7] = tags.tag(new ItemStack(Material.COAL, 3), Ammunition.NBT_KEY, "rifle_ammo");

		assertTrue(service.hasAmmunition(playerWith(slots), weapon));
	}

	@Test
	@DisplayName("foreign stacks and the off hand never count")
	void foreignAndOffHandNeverCount() {
		ItemStack[] slots = FakePlayerInventory.slots();
		slots[0] = tags.tag(new ItemStack(Material.COAL, 64), Ammunition.NBT_KEY, 5);
		slots[1] = tags.tag(new ItemStack(Material.COAL, 64), Ammunition.NBT_KEY, "other_plugin_ammo");
		slots[2] = tags.tag(new ItemStack(Material.IRON_INGOT, 64), Ammunition.NBT_KEY, "rifle_ammo");
		slots[3] = tags.tag(new ItemStack(Material.COAL, 3), Ammunition.NBT_KEY, "rifle_ammo");
		slots[FakePlayerInventory.OFF_HAND] = tags.tag(new ItemStack(Material.COAL, 64), Ammunition.NBT_KEY,
		                                               "rifle_ammo");

		assertFalse(service.hasAmmunition(playerWith(slots), weapon));
	}

	private static Player playerWith(ItemStack[] slots) {
		PlayerInventory inventory = FakePlayerInventory.of(slots);
		Player          player    = mock(Player.class);
		when(player.getInventory()).thenReturn(inventory);
		return player;
	}

}
