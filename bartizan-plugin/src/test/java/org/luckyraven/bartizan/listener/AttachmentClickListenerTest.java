package org.luckyraven.bartizan.listener;

import com.cryptomorin.xseries.XSound;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.luckyraven.bartizan.attachment.AttachmentFixture;
import org.luckyraven.bartizan.attachment.AttachmentPage;
import org.luckyraven.bartizan.attachment.AttachmentService;
import org.luckyraven.bartizan.attachment.AttachmentTag;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("clicking an attachment onto a gun")
class AttachmentClickListenerTest {

	private static final int SLOT = 4;

	private final Player          player    = mock(Player.class);
	private final PlayerInventory inventory = mock(PlayerInventory.class);
	private final List<Runnable>  nextTick  = new ArrayList<>();
	private final List<String>    sounds    = new ArrayList<>();

	@TempDir
	Path tempDir;

	private AttachmentFixture             server;
	private AttachmentPage                page;
	private AttachmentClickListener       listener;
	private MockedStatic<Bukkit>          bukkit;
	private MockedStatic<XSound>          xsound;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(tempDir, "rifle", "knife", "grenade");

		bukkit       = mockStatic(Bukkit.class, CALLS_REAL_METHODS); // the item factory stays
		// which sound is asked for; playing it needs a server
		xsound = mockStatic(XSound.class);
		xsound.when(() -> XSound.of(anyString())).thenAnswer(call -> {
			sounds.add(call.getArgument(0));
			return Optional.empty();
		});
		BukkitScheduler scheduler = mock(BukkitScheduler.class);
		bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
		when(scheduler.runTask(any(JavaPlugin.class), any(Runnable.class))).thenAnswer(call -> {
			nextTick.add(call.getArgument(1));
			return null;
		});

		JavaPlugin        plugin  = mock(JavaPlugin.class);
		AttachmentService service = new AttachmentService(server.service, server.attachments);
		page = spy(new AttachmentPage(plugin, null, service, server.attachments));
		doNothing().when(page).open(any(), anyInt());
		listener = new AttachmentClickListener(plugin, service, page);

		when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
		when(player.getInventory()).thenReturn(inventory);
	}

	@AfterEach
	void tearDown() {
		bukkit.close();
		xsound.close();
		server.close();
	}

	private <T extends InventoryClickEvent> T event(Class<T> type, ClickType click, ItemStack current,
	                                                ItemStack cursor) {
		T         event = mock(type);
		Inventory top   = mock(Inventory.class);
		when(top.getType()).thenReturn(InventoryType.CRAFTING);
		when(event.getInventory()).thenReturn(top);
		when(event.getClickedInventory()).thenReturn(inventory);
		when(event.getWhoClicked()).thenReturn(player);
		when(event.getClick()).thenReturn(click);
		when(event.getSlot()).thenReturn(SLOT);
		when(event.getCurrentItem()).thenReturn(current);
		when(event.getCursor()).thenReturn(cursor);
		return event;
	}

	private InventoryClickEvent click(ClickType click, ItemStack current, ItemStack cursor) {
		return event(InventoryClickEvent.class, click, current, cursor);
	}

	private void assertUntouched(InventoryClickEvent event) {
		verify(event, never()).setCancelled(anyBoolean());
		verify(inventory, never()).setItem(anyInt(), any());
		verify(player, never()).setItemOnCursor(any());
		verify(player, never()).sendMessage(anyString());
		assertEquals(List.of(), nextTick);
	}

	@ParameterizedTest
	@EnumSource(value = ClickType.class, names = {"LEFT", "RIGHT"})
	@DisplayName("the event is cancelled first, then the gun written, then the cursor")
	void putsOn(ClickType type) {
		InventoryClickEvent event = click(type, server.gun("rifle"), server.loose("grip"));

		listener.onClick(event);

		InOrder order = inOrder(event, inventory, player);
		order.verify(event).setCancelled(true);
		order.verify(inventory).setItem(eq(SLOT), argThat(gun -> AttachmentTag.names(gun).containsValue("grip")));
		order.verify(player).setItemOnCursor(null);
		verify(player).sendMessage(BartizanMessages.ATTACHMENT_ON.toString().replace("%attachment%", gripName()));
		assertEquals(List.of("BLOCK_IRON_DOOR_CLOSE"), sounds);

		verify(player, never()).updateInventory();
		nextTick.forEach(Runnable::run);
		verify(player).updateInventory();
	}

	private String gripName() {
		return org.luckyraven.bartizan.util.BartizanChatUtil.color(
				server.attachments.get("grip").orElseThrow().displayName());
	}

	@Test
	@DisplayName("a refusal keeps both items and says why")
	void refusal() {
		ItemStack           gun    = server.with(server.gun("rifle"), "grip");
		ItemStack           cursor = server.loose("grip");
		InventoryClickEvent event  = click(ClickType.LEFT, gun, cursor);

		listener.onClick(event);

		verify(event).setCancelled(true);
		verify(inventory, never()).setItem(anyInt(), any());
		verify(player, never()).setItemOnCursor(any());
		verify(player).sendMessage(BartizanMessages.ATTACHMENT_PLACE_TAKEN.toString());
		assertEquals(List.of("BLOCK_NOTE_BLOCK_BASS"), sounds);
		assertEquals(1, cursor.getAmount());
	}

	@ParameterizedTest
	@EnumSource(value = ClickType.class,
			names = {"SHIFT_LEFT", "SHIFT_RIGHT", "NUMBER_KEY", "DOUBLE_CLICK", "DROP", "CONTROL_DROP"})
	@DisplayName("every other click stays vanilla")
	void otherClicks(ClickType type) {
		InventoryClickEvent event = click(type, server.gun("rifle"), server.loose("grip"));

		listener.onClick(event);

		assertUntouched(event);
	}

	@Test
	@DisplayName("another screen stays vanilla")
	void otherScreen() {
		InventoryClickEvent event = click(ClickType.LEFT, server.gun("rifle"), server.loose("grip"));
		Inventory           chest = mock(Inventory.class);
		when(chest.getType()).thenReturn(InventoryType.CHEST);
		when(event.getInventory()).thenReturn(chest);

		listener.onClick(event);

		assertUntouched(event);
	}

	@Test
	@DisplayName("a knife, a stack of grenades and the crafting grid stay vanilla")
	void notAGun() {
		ItemStack grenades = server.gun("grenade");
		grenades.setAmount(3);
		InventoryClickEvent knife = click(ClickType.LEFT, server.gun("knife"), server.loose("grip"));
		InventoryClickEvent stack = click(ClickType.LEFT, grenades, server.loose("grip"));
		InventoryClickEvent grid  = click(ClickType.LEFT, server.gun("rifle"), server.loose("grip"));
		when(grid.getClickedInventory()).thenReturn(mock(Inventory.class));

		listener.onClick(knife);
		listener.onClick(stack);
		listener.onClick(grid);

		assertUntouched(knife);
		assertUntouched(stack);
		assertUntouched(grid);
	}

	@Test
	@DisplayName("a right click with an empty cursor keeps the gun and opens its page on the next tick")
	void opensPage() {
		ItemStack           air   = mock(ItemStack.class);
		InventoryClickEvent event = click(ClickType.RIGHT, server.gun("rifle"), air);
		when(air.getType()).thenReturn(Material.AIR);

		listener.onClick(event);

		verify(event).setCancelled(true);
		verify(inventory, never()).setItem(anyInt(), any());
		verify(page, never()).open(any(), anyInt());
		nextTick.forEach(Runnable::run);
		verify(page).open(player, SLOT);
	}

	@Test
	@DisplayName("a left click with an empty cursor picks the gun up as always")
	void picksUp() {
		InventoryClickEvent event = click(ClickType.LEFT, server.gun("rifle"), null);

		listener.onClick(event);

		assertUntouched(event);
	}

	@Test
	@DisplayName("in creative the gun is not replaced by the attachment, and the player is told")
	void creative() {
		InventoryClickEvent event = event(InventoryCreativeEvent.class, ClickType.CREATIVE, server.gun("rifle"),
		                                  server.loose("grip"));

		listener.onClick(event);

		verify(event).setCancelled(true);
		verify(inventory, never()).setItem(anyInt(), any());
		verify(player, never()).setItemOnCursor(any());
		verify(player).sendMessage(BartizanMessages.ATTACHMENT_CREATIVE.toString());
	}

	@Test
	@DisplayName("in creative every other change of a slot stays vanilla")
	void creativeOther() {
		InventoryClickEvent event = event(InventoryCreativeEvent.class, ClickType.CREATIVE, server.gun("rifle"), null);

		listener.onClick(event);

		assertUntouched(event);
	}

}
