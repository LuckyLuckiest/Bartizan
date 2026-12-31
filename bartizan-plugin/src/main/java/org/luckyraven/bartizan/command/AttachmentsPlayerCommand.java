package org.luckyraven.bartizan.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.luckyraven.bartizan.attachment.AttachmentPage;
import org.luckyraven.bartizan.attachment.AttachmentService;
import org.luckyraven.bartizan.file.BartizanMessages;

/** {@code /attachments}, for every player: the page of the gun in the main hand. */
public final class AttachmentsPlayerCommand implements CommandExecutor {

	private final AttachmentService service;
	private final AttachmentPage    page;

	public AttachmentsPlayerCommand(AttachmentService service, AttachmentPage page) {
		this.service = service;
		this.page    = page;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage("Only a player can use this command.");
			return true;
		}

		int slot = player.getInventory().getHeldItemSlot();
		if (service.isGun(player.getInventory().getItem(slot))) page.open(player, slot);
		else player.sendMessage(BartizanMessages.ATTACHMENT_NOT_A_GUN.toString());
		return true;
	}

}
