package org.luckyraven.bartizan.command;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.bartizan.attachment.AttachmentFixture;
import org.luckyraven.bartizan.attachment.AttachmentTag;
import org.luckyraven.keystone.command.argument.Argument;
import org.luckyraven.keystone.datastructure.Tree;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** {@code /bartizan attachment give <player> <name> <amount>}. */
class AttachmentCommandTest {

	@TempDir
	Path folder;

	private final CommandSender   console   = mock(CommandSender.class);
	private final Player          player    = mock(Player.class);
	private final PlayerInventory inventory = mock(PlayerInventory.class);

	private AttachmentFixture server;
	private Argument          amount;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(folder, "rifle");

		PluginManager plugins = mock(PluginManager.class);
		when(plugins.getPermissions()).thenReturn(Collections.emptySet());
		when(Bukkit.getServer().getPluginManager()).thenReturn(plugins);
		when(Bukkit.getServer().getPlayerExact("Sam")).thenReturn(player);
		when(player.getName()).thenReturn("Sam");
		when(player.getInventory()).thenReturn(inventory);
		when(player.getWorld()).thenReturn(mock(World.class));
		when(inventory.addItem(any())).thenReturn(new HashMap<>());

		Bartizan       bartizan = mock(Bartizan.class);
		Tree<Argument> tree     = new Tree<>();
		Argument       parent   = new Argument(bartizan, "attachment", tree);
		tree.add(parent.getNode());

		Argument give = new AttachmentGiveCommand(bartizan, tree, parent, server.attachments);
		Argument to   = give.getNode().getChildren().get(0).getData();
		Argument name = to.getNode().getChildren().get(0).getData();
		amount = name.getNode().getChildren().get(0).getData();
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	private void give(String name, String count) {
		amount.getAction().accept(amount, console, new String[] {"attachment", "give", "Sam", name, count});
	}

	@Test
	void seventyAreStacksOfSixtyFourAndSix() {
		give("Grip", "70");

		ArgumentCaptor<ItemStack[]> items = ArgumentCaptor.forClass(ItemStack[].class);
		verify(inventory).addItem(items.capture());
		assertEquals(2, items.getValue().length);
		assertEquals(64, items.getValue()[0].getAmount());
		assertEquals(6, items.getValue()[1].getAmount());
		assertEquals("grip", AttachmentTag.nameOf(items.getValue()[1]));
	}

	@Test
	void anUnknownNameSaysSoAndGivesNothing() {
		give("laser", "3");

		ArgumentCaptor<String> said = ArgumentCaptor.forClass(String.class);
		verify(console).sendMessage(said.capture());
		assertTrue(said.getValue().contains("laser"), said.getValue());
		verify(inventory, never()).addItem(any());
	}

}
