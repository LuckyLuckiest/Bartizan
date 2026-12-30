package org.luckyraven.bartizan.fire;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("PluginFireRegistry.ignite - a weapon's fire asks first (BZ-FA-21)")
class PluginFireRegistryIgniteTest {

	@Test
	@DisplayName("a refused ignite event leaves the block alone, an allowed one burns and is tracked")
	void ignite_asksFirst() {
		for (boolean refused : new boolean[]{true, false}) {
			PluginFireRegistry registry = new PluginFireRegistry();
			World              world    = mock(World.class);
			when(world.getUID()).thenReturn(UUID.randomUUID());
			Block block = mock(Block.class);
			when(block.getWorld()).thenReturn(world);

			try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
				PluginManager plugins = mock(PluginManager.class);
				bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
				doAnswer(call -> {
					call.<BlockIgniteEvent>getArgument(0).setCancelled(refused);
					return null;
				}).when(plugins).callEvent(any(BlockIgniteEvent.class));

				assertEquals(!refused, registry.ignite(block, mock(Player.class)));
			}

			assertEquals(!refused, registry.isTracked(block));
			if (refused) {
				verify(block, never()).setType(any());
			} else {
				verify(block).setType(Material.FIRE);
			}
		}
	}

}
