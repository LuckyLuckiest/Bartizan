package org.luckyraven.bartizan.attachment;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.keystone.cooldown.InMemoryCooldownService;
import org.luckyraven.keystone.inventory.InventoryService;
import org.luckyraven.keystone.inventory.spi.MenuHolder;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("the page of a gun shows its four places and takes attachments off")
class AttachmentPageTest {

	private static final int SLOT = 4;

	private final ItemStack[]     slots     = new ItemStack[36];
	private final ItemStack[]     shown     = new ItemStack[9];
	private final Player          player    = mock(Player.class);
	private final PlayerInventory inventory = mock(PlayerInventory.class);
	private final List<Runnable>  nextTick  = new ArrayList<>();

	@TempDir
	Path tempDir;

	private AttachmentFixture               server;
	private AttachmentPage                  page;
	private MenuHolder                      holder;
	private MockedStatic<Bukkit>            bukkit;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(tempDir, "rifle", "rocket_launcher");

		bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS); // the item factory stays
		bukkit.when(Bukkit::getVersion).thenReturn("git-Spigot (MC: 1.16.5)");
		bukkit.when(Bukkit::getBukkitVersion).thenReturn("1.16.5-R0.1-SNAPSHOT");
		bukkit.when(() -> Bukkit.createInventory(any(), anyInt(), anyString())).thenAnswer(call -> {
			Inventory view = mock(Inventory.class);
			// the first one is the one the player sees, the later ones only carry a redraw
			if (holder == null) {
				holder = (MenuHolder) call.<InventoryHolder>getArgument(0);
				when(view.getSize()).thenReturn(9);
				when(view.getHolder()).thenReturn(holder);
				when(view.getItem(anyInt())).thenAnswer(get -> shown[get.<Integer>getArgument(0)]);
				doAnswer(set -> shown[set.<Integer>getArgument(0)] = set.getArgument(1))
						.when(view).setItem(anyInt(), any());
			}
			return view;
		});
		BukkitScheduler scheduler = mock(BukkitScheduler.class);
		bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
		when(scheduler.runTask(any(JavaPlugin.class), any(Runnable.class))).thenAnswer(call -> {
			nextTick.add(call.getArgument(1));
			return null;
		});

		when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
		when(player.getUniqueId()).thenReturn(java.util.UUID.randomUUID());
		when(player.getInventory()).thenReturn(inventory);
		when(inventory.getStorageContents()).thenReturn(slots);
		when(inventory.getItem(anyInt())).thenAnswer(call -> slots[call.<Integer>getArgument(0)]);
		doAnswer(call -> slots[call.<Integer>getArgument(0)] = call.getArgument(1)).when(inventory)
				.setItem(anyInt(), any());
		when(inventory.addItem(any())).thenReturn(new java.util.HashMap<>());

		page = new AttachmentPage(mock(JavaPlugin.class), new InventoryService(new InMemoryCooldownService()),
		                          new AttachmentService(server.service, server.attachments), server.attachments);
	}

	@AfterEach
	void tearDown() {
		bukkit.close();
		server.close();
	}

	private void click(int slot) {
		InventoryClickEvent event = mock(InventoryClickEvent.class);
		when(event.getSlot()).thenReturn(slot);
		when(event.getRawSlot()).thenReturn(slot);
		when(event.getClick()).thenReturn(ClickType.LEFT);
		when(event.getCurrentItem()).thenReturn(shown[slot]);
		holder.target().dispatchClick(event, player);
	}

	private static String name(ItemStack item) {
		return item.getItemMeta().getDisplayName();
	}

	@Test
	@DisplayName("four places, the used one with the attachment and how to take it off")
	void fourPlaces() {
		slots[SLOT] = server.with(server.gun("rifle"), "grip");

		page.open(player, SLOT);

		assertEquals(Material.GRAY_STAINED_GLASS_PANE, shown[1].getType());
		assertEquals(BartizanMessages.ATTACHMENT_PAGE_FREE.toString().replace("%place%", "Muzzle"), name(shown[1]));
		assertEquals("grip", AttachmentTag.nameOf(shown[5]));
		List<String> lore = shown[5].getItemMeta().getLore();
		assertEquals(BartizanMessages.ATTACHMENT_PAGE_TAKE_OFF.toString(), lore.get(lore.size() - 1));
		assertEquals(Material.GRAY_STAINED_GLASS_PANE, shown[3].getType());
		assertEquals(Material.GRAY_STAINED_GLASS_PANE, shown[7].getType());
		for (int slot : new int[]{0, 2, 4, 6, 8}) assertNull(shown[slot]);
	}

	@Test
	@DisplayName("a name whose file is gone is a barrier that nothing happens to")
	void missing() throws Exception {
		slots[SLOT] = server.with(server.gun("rifle"), "grip");
		Files.delete(tempDir.resolve("attachment/grip.yml"));
		server.attachments.load();

		page.open(player, SLOT);
		click(5);

		assertEquals(Material.BARRIER, shown[5].getType());
		assertEquals(List.of(BartizanMessages.ATTACHMENT_PAGE_MISSING_NOTE.toString()), shown[5].getItemMeta().getLore());
		assertTrue(AttachmentTag.names(slots[SLOT]).containsValue("grip"));
		verify(player, never()).sendMessage(anyString());
	}

	@Test
	@DisplayName("a click takes it off, says so and draws the page again")
	void takeOff() {
		slots[SLOT] = server.with(server.gun("rifle"), "grip");

		page.open(player, SLOT);
		click(5);

		assertTrue(AttachmentTag.names(slots[SLOT]).isEmpty());
		verify(inventory).addItem(argThat((ItemStack item) -> "grip".equals(AttachmentTag.nameOf(item))));
		verify(player).sendMessage(startsWith(BartizanMessages.ATTACHMENT_OFF.toString().split("%attachment%")[0]));
		assertEquals(Material.GRAY_STAINED_GLASS_PANE, shown[5].getType());
		assertEquals(List.of(), nextTick);
	}

	@Test
	@DisplayName("the page closes when nothing is left and nothing fits")
	void closesWhenEmpty() {
		slots[SLOT] = server.with(server.gun("rocket_launcher"), "grip");

		page.open(player, SLOT);
		click(5);
		nextTick.forEach(Runnable::run);

		assertTrue(AttachmentTag.names(slots[SLOT]).isEmpty());
		verify(player).closeInventory();
	}

	@Test
	@DisplayName("a gun that was moved closes the page")
	void notThere() {
		slots[SLOT] = server.with(server.gun("rifle"), "grip");
		page.open(player, SLOT);
		slots[SLOT] = server.with(server.gun("rifle"), "grip"); // another gun

		click(5);
		nextTick.forEach(Runnable::run);

		verify(player).sendMessage(BartizanMessages.ATTACHMENT_NOT_THERE.toString());
		verify(player).closeInventory();
		assertFalse(AttachmentTag.names(slots[SLOT]).isEmpty());
	}

}
