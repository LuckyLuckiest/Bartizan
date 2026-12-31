package org.luckyraven.bartizan.attachment;

import com.cryptomorin.xseries.XMaterial;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.keystone.inventory.InventoryService;
import org.luckyraven.keystone.inventory.chest.ChestMenu;
import org.luckyraven.keystone.inventory.chest.ChestMenuBuilder;
import org.luckyraven.keystone.inventory.click.ClickContext;
import org.luckyraven.keystone.inventory.click.ClickHandler;
import org.luckyraven.keystone.inventory.component.ItemComponent;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.sound.SoundEffect;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The one row that shows what is on a gun. A click on an attachment takes it off. */
public class AttachmentPage {

	private static final int[] SLOTS = {1, 3, 5, 7}; // muzzle, sight, grip, magazine

	private final JavaPlugin        plugin;
	private final InventoryService  inventories;
	private final AttachmentService service;
	private final AttachmentAddon   attachments;

	public AttachmentPage(JavaPlugin plugin, InventoryService inventories, AttachmentService service,
	                      AttachmentAddon attachments) {
		this.plugin      = plugin;
		this.inventories = inventories;
		this.service     = service;
		this.attachments = attachments;
	}

	/** Shows the gun in {@code slot} of the player's inventory; nothing happens when there is none. */
	public void open(Player player, int slot) {
		ItemStack gun = player.getInventory().getItem(slot);
		if (service.isGun(gun)) draw(slot, gun, WeaponService.getWeaponUUID(gun)).open(player);
	}

	/** The sound and the line for what happened, only for this player. */
	public void tell(Player player, AttachmentService.Answer answer, BartizanMessages done, String name) {
		boolean          ok   = answer == AttachmentService.Answer.DONE;
		BartizanMessages text = ok ? done : BartizanMessages.valueOf("ATTACHMENT_" + answer.name());

		new SoundEffect(SoundEffect.SoundType.VANILLA, ok ? "BLOCK_IRON_DOOR_CLOSE" : "BLOCK_NOTE_BLOCK_BASS", 1, 1)
				.playSound(player);
		player.sendMessage(text.toString().replace("%attachment%", displayName(name)));
	}

	private String displayName(String name) {
		return attachments.get(name).map(one -> BartizanChatUtil.color(one.displayName())).orElse(name);
	}

	private ChestMenu draw(int slot, ItemStack gun, UUID gunId) {
		ChestMenuBuilder menu = ChestMenu.builder(inventories)
		                                 .title(BartizanMessages.ATTACHMENT_PAGE_TITLE.toString())
		                                 .rows(1);
		Map<AttachmentPlace, String> names = AttachmentTag.names(gun);
		for (AttachmentPlace place : AttachmentPlace.values()) {
			menu.slot(SLOTS[place.ordinal()], component(slot, gun, gunId, place, names.get(place)));
		}
		return menu.build();
	}

	private ItemComponent component(int slot, ItemStack gun, UUID gunId, AttachmentPlace place, String name) {
		if (name == null) {
			String word = BartizanMessages.valueOf("ATTACHMENT_" + place.name()).toString();
			return icon(XMaterial.GRAY_STAINED_GLASS_PANE,
			            BartizanMessages.ATTACHMENT_PAGE_FREE.toString().replace("%place%", word), List.of());
		}

		ItemStack shown = attachments.get(name).map(one -> AttachmentTag.peek(gun, place, one)).orElse(null);
		if (shown == null) {
			return icon(XMaterial.BARRIER,
			            BartizanMessages.ATTACHMENT_PAGE_MISSING.toString().replace("%attachment%", name),
			            List.of(BartizanMessages.ATTACHMENT_PAGE_MISSING_NOTE.toString()));
		}

		// this copy is only looked at, the player gets a fresh one from the service
		ItemMeta meta = shown.getItemMeta();
		if (meta != null) {
			List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
			lore.add(BartizanMessages.ATTACHMENT_PAGE_TAKE_OFF.toString());
			meta.setLore(lore);
			shown.setItemMeta(meta);
		}
		ClickHandler takeOff = click -> takeOff(click, slot, gunId, place, name);
		return ItemComponent.of(shown).onLeftClick(takeOff).onRightClick(takeOff);
	}

	private static ItemComponent icon(XMaterial material, String title, List<String> lore) {
		return ItemComponent.of(new ItemBuilder(material.get()).setDisplayName(title).setLore(lore).build());
	}

	private void takeOff(ClickContext click, int slot, UUID gunId, AttachmentPlace place, String name) {
		Player                   player = click.player();
		AttachmentService.Answer answer = service.takeOff(player, slot, gunId, place, name);
		tell(player, answer, BartizanMessages.ATTACHMENT_OFF, name);

		boolean   done = answer == AttachmentService.Answer.DONE;
		ItemStack gun  = player.getInventory().getItem(slot);
		if (done && service.hasPlaces(gun)) {
			// in place and at once, so a second click finds what is there now
			((ChestMenu) click.menu()).adoptComponentsFrom(draw(slot, gun, gunId));
		} else if (done || answer == AttachmentService.Answer.NOT_THERE) {
			// not inside the click event
			Bukkit.getScheduler().runTask(plugin, player::closeInventory);
		}
	}

}
