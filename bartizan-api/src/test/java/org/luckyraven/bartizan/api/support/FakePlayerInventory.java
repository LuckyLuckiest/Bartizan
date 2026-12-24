package org.luckyraven.bartizan.api.support;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Arrays;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A mocked {@link PlayerInventory} backed by a real 41-slot array laid out like the server's: 0-35 storage (hotbar
 * first), 36-39 armour, 40 off hand. {@code containsAtLeast} and {@code removeItem} keep Mockito's defaults (false,
 * nothing removed), which is what the server answers for a stack that is not {@code isSimilar} to the probe: an old
 * NBTAPI-tagged stack never is.
 */
public final class FakePlayerInventory {

	public static final int OFF_HAND = 40;

	private FakePlayerInventory() {
	}

	public static PlayerInventory of(ItemStack[] slots) {
		PlayerInventory inventory = mock(PlayerInventory.class);

		when(inventory.getSize()).thenReturn(slots.length);
		when(inventory.getStorageContents()).thenAnswer(i -> Arrays.copyOf(slots, 36));
		when(inventory.getContents()).thenAnswer(i -> slots.clone());
		when(inventory.getItem(anyInt())).thenAnswer(i -> slots[(int) i.getArgument(0)]);
		when(inventory.getItemInOffHand()).thenAnswer(i -> slots[OFF_HAND]);
		doAnswer(i -> {
			slots[(int) i.getArgument(0)] = i.getArgument(1);
			return null;
		}).when(inventory).setItem(anyInt(), any());

		return inventory;
	}

	public static ItemStack[] slots() {
		return new ItemStack[41];
	}

}
