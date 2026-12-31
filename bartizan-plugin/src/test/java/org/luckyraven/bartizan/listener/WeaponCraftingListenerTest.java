package org.luckyraven.bartizan.listener;

import org.bukkit.Material;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.attachment.AttachmentFixture;

import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("the crafting table uses up no attachment")
class WeaponCraftingListenerTest {

	private final CraftingInventory table = mock(CraftingInventory.class);

	@TempDir
	Path tempDir;

	private AttachmentFixture server;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(tempDir, "rifle");
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	@DisplayName("two grips and a chest are no shulker box")
	void grips() {
		craft(server.loose("grip"), new ItemStack(Material.CHEST), server.loose("grip"));
		verify(table).setResult(null);
	}

	@Test
	@DisplayName("two plain shulker shells and a chest still are one")
	void plain() {
		craft(new ItemStack(Material.SHULKER_SHELL), new ItemStack(Material.CHEST), new ItemStack(Material.SHULKER_SHELL));
		verify(table, never()).setResult(any());
	}

	private void craft(ItemStack... items) {
		when(table.getMatrix()).thenReturn(items);
		PrepareItemCraftEvent event = mock(PrepareItemCraftEvent.class);
		when(event.getInventory()).thenReturn(table);
		new WeaponCraftingListener(server.service).onPrepareItemCraft(event);
	}

}
