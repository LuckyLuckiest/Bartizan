package org.luckyraven.bartizan.listener;

import org.bukkit.World;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingBreakEvent.RemoveCause;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("BlockDamageUnloadListener")
class BlockDamageUnloadListenerTest {

	@Test
	@DisplayName("BZ-RT-28: an item frame stays while its wall is missing for a while, and falls for every other reason")
	void onHangingBreak_wallComesBack() {
		BlockDamageManager manager = mock(BlockDamageManager.class);
		World              world   = mock(World.class);
		BoundingBox        box     = new BoundingBox(0, 0, 0, 1, 1, 1);
		ItemFrame          frame   = mock(ItemFrame.class);
		when(frame.getWorld()).thenReturn(world);
		when(frame.getBoundingBox()).thenReturn(box);

		for (RemoveCause cause : RemoveCause.values()) {
			for (boolean hole : new boolean[]{true, false}) {
				when(manager.isHoleAt(world, box)).thenReturn(hole);
				HangingBreakEvent event = new HangingBreakEvent(frame, cause);
				new BlockDamageUnloadListener(manager).onHangingBreak(event);

				boolean byItself = cause == RemoveCause.PHYSICS || cause == RemoveCause.OBSTRUCTION;
				assertEquals(hole && byItself, event.isCancelled(), cause + " " + hole);
			}
		}
	}

}
