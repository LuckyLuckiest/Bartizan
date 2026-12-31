package org.luckyraven.bartizan.listener;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.bartizan.attachment.AttachmentPage;
import org.luckyraven.bartizan.attachment.AttachmentService;
import org.luckyraven.bartizan.attachment.AttachmentTag;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.keystone.bean.autowire.AutowireTarget;
import org.luckyraven.keystone.bean.listener.ListenerHandler;

/**
 * In the player's own screen: an attachment clicked onto a gun goes on it, a right click with an empty cursor opens
 * the page to take one off. Every other click stays as the game has it.
 */
@ListenerHandler
@AutowireTarget({AttachmentService.class, AttachmentPage.class})
public class AttachmentClickListener implements Listener {

	private final JavaPlugin        plugin;
	private final AttachmentService service;
	private final AttachmentPage    page;

	public AttachmentClickListener(JavaPlugin plugin, AttachmentService service, AttachmentPage page) {
		this.plugin  = plugin;
		this.service = service;
		this.page    = page;
	}

	@EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
	public void onClick(InventoryClickEvent event) {
		if (!(event.getWhoClicked() instanceof Player player)) return;

		ItemStack gun    = event.getCurrentItem();
		ItemStack cursor = event.getCursor();
		String    name   = AttachmentTag.nameOf(cursor);

		// creative has no clicks, the client only says what a slot holds now: it would replace the gun
		if (event instanceof InventoryCreativeEvent) {
			if (name == null || !service.isGun(gun)) return;
			event.setCancelled(true);
			page.tell(player, AttachmentService.Answer.CREATIVE, BartizanMessages.ATTACHMENT_ON, name);
			return;
		}

		ClickType click = event.getClick();
		if (click != ClickType.LEFT && click != ClickType.RIGHT) return;
		if (event.getInventory().getType() != InventoryType.CRAFTING) return;
		if (!(event.getClickedInventory() instanceof PlayerInventory inventory) || !service.isGun(gun)) return;

		int slot = event.getSlot();
		if (name != null) {
			AttachmentService.PutOn result = service.putOn(player, gun, cursor);
			event.setCancelled(true);
			if (result.answer() == AttachmentService.Answer.DONE) {
				inventory.setItem(slot, result.gun());
				player.setItemOnCursor(result.cursor());
				Bukkit.getScheduler().runTask(plugin, player::updateInventory);
			}
			page.tell(player, result.answer(), BartizanMessages.ATTACHMENT_ON, name);
		} else if (click == ClickType.RIGHT && (cursor == null || cursor.getType().isAir()) && service.hasPlaces(gun)) {
			event.setCancelled(true);
			Bukkit.getScheduler().runTask(plugin, () -> page.open(player, slot));
		}
	}

}
