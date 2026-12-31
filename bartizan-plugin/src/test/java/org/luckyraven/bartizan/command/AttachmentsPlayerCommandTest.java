package org.luckyraven.bartizan.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.attachment.AttachmentPage;
import org.luckyraven.bartizan.attachment.AttachmentService;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("/attachments")
class AttachmentsPlayerCommandTest {

	private final AttachmentService        service = mock(AttachmentService.class);
	private final AttachmentPage           page    = mock(AttachmentPage.class);
	private final AttachmentsPlayerCommand command = new AttachmentsPlayerCommand(service, page);

	@Test
	@DisplayName("everybody may use it, /bartizan stays with operators")
	void permissions() throws Exception {
		YamlConfiguration yaml = new YamlConfiguration();
		try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
			yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}

		assertEquals("bartizan.attachments", yaml.getString("commands.attachments.permission"));
		assertEquals("true", String.valueOf(yaml.get("permissions.bartizan.attachments.default")));
		assertEquals("op", yaml.getString("permissions.bartizan.command.main.default"));
	}

	@Test
	@DisplayName("opens the page of the gun in the main hand")
	void opens() {
		Player          player    = mock(Player.class);
		PlayerInventory inventory = mock(PlayerInventory.class);
		when(player.getInventory()).thenReturn(inventory);
		when(inventory.getHeldItemSlot()).thenReturn(3);
		when(service.isGun(null)).thenReturn(true);

		command.onCommand(player, mock(Command.class), "attachments", new String[0]);

		verify(page).open(player, 3);
	}

	@Test
	@DisplayName("the console gets one line")
	void console() {
		CommandSender console = mock(CommandSender.class);

		command.onCommand(console, mock(Command.class), "attachments", new String[0]);

		verify(console).sendMessage(anyString());
		verifyNoInteractions(page);
	}

}
