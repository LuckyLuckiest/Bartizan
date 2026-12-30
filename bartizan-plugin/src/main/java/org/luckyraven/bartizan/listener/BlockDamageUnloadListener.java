package org.luckyraven.bartizan.listener;

import org.bukkit.entity.Hanging;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.hanging.HangingBreakEvent.RemoveCause;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.keystone.bean.autowire.AutowireTarget;
import org.luckyraven.keystone.bean.listener.ListenerHandler;

/**
 * Writes back every block a weapon broke in {@code RESTORE} mode in a world that is unloading, before the unload
 * saves its chunks with the block still {@code AIR} (BZ-RT-15 — the plugin-disable half is
 * {@code WeaponRaytracerImpl#onShutdown}).
 */
@ListenerHandler
@AutowireTarget({BlockDamageManager.class})
public class BlockDamageUnloadListener implements Listener {

	private final BlockDamageManager blockDamageManager;

	public BlockDamageUnloadListener(BlockDamageManager blockDamageManager) {
		this.blockDamageManager = blockDamageManager;
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onWorldUnload(WorldUnloadEvent event) {
		blockDamageManager.restoreWorld(event.getWorld());
	}

	/** A picture or item frame looks for its wall by itself; a wall that comes back is not gone (BZ-RT-28). */
	@EventHandler(ignoreCancelled = true)
	public void onHangingBreak(HangingBreakEvent event) {
		if (event.getCause() != RemoveCause.PHYSICS && event.getCause() != RemoveCause.OBSTRUCTION) return;

		Hanging hanging = event.getEntity();
		if (blockDamageManager.isHoleAt(hanging.getWorld(), hanging.getBoundingBox())) event.setCancelled(true);
	}

}
