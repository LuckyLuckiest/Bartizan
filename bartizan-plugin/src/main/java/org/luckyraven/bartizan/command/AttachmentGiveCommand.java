package org.luckyraven.bartizan.command;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.bartizan.attachment.Attachment;
import org.luckyraven.bartizan.attachment.AttachmentAddon;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.keystone.command.argument.Argument;
import org.luckyraven.keystone.command.argument.SubArgument;
import org.luckyraven.keystone.command.argument.types.OptionalArgument;
import org.luckyraven.keystone.datastructure.Tree;
import org.luckyraven.keystone.util.TriConsumer;

import java.util.List;
import java.util.Locale;

/** {@code /bartizan attachment give <player> <name> [amount]}. */
class AttachmentGiveCommand extends SubArgument {

	// 36 slots of 64, as for weapons and ammunition
	private static final int MAX_AMOUNT = 2304;

	private final Bartizan        bartizan;
	private final Tree<Argument>  tree;
	private final AttachmentAddon attachments;

	protected AttachmentGiveCommand(Bartizan bartizan, Tree<Argument> tree, Argument parent,
	                                AttachmentAddon attachments) {
		super(bartizan, "give", tree, parent);

		this.bartizan    = bartizan;
		this.tree        = tree;
		this.attachments = attachments;

		attachmentGive();
	}

	@Override
	protected TriConsumer<Argument, CommandSender, String[]> action() {
		return (argument, sender, args) -> sender.sendMessage(
				BartizanChatUtil.setArguments(BartizanMessages.ARGUMENTS_MISSING.toString(), "<player> <name>"));
	}

	private void attachmentGive() {
		OptionalArgument player = new OptionalArgument(bartizan, tree, (argument, sender, args) -> sender.sendMessage(
				BartizanChatUtil.setArguments(BartizanMessages.ARGUMENTS_MISSING.toString(), "<name>")),
				sender -> Bukkit.getOnlinePlayers().stream().map(Player::getName).toList());

		OptionalArgument name = new OptionalArgument(bartizan, tree, (argument, sender, args) ->
				handleGive(sender, args[2], args[3], 1),
				sender -> attachments.all().stream().map(Attachment::name).toList());

		OptionalArgument amount = new OptionalArgument(bartizan, tree, (argument, sender, args) -> {
			int giveAmount;

			try {
				giveAmount = Integer.parseInt(args[4]);
			} catch (NumberFormatException exception) {
				sender.sendMessage(BartizanChatUtil.commandMessage(
						BartizanMessages.MUST_BE_NUMBERS.toString().replace("%command%", args[4])));
				return;
			}

			handleGive(sender, args[2], args[3], giveAmount);
		}, sender -> List.of("<amount>"));

		player.setDisplayName("player");
		name.setDisplayName("name");
		amount.setDisplayName("amount");

		name.addSubArgument(amount);
		player.addSubArgument(name);
		this.addSubArgument(player);
	}

	private void handleGive(CommandSender sender, String playerName, String name, int amount) {
		Player target = Bukkit.getPlayerExact(playerName);
		if (target == null) {
			sender.sendMessage(BartizanMessages.PLAYER_NOT_FOUND.toString().replace("%player%", playerName));
			return;
		}

		Attachment attachment = attachments.get(name.toLowerCase(Locale.ROOT)).orElse(null);
		if (attachment == null) {
			sender.sendMessage(BartizanMessages.INVALID_ATTACHMENT.toString().replace("%args%", name));
			return;
		}

		int given = give(target, attachment, amount);
		target.sendMessage(BartizanMessages.RECEIVED_ATTACHMENT.toString()
		                                                       .replace("%attachment%", name)
		                                                       .replace("%amount%", String.valueOf(given)));

		if (!sender.equals(target)) {
			sender.sendMessage(BartizanMessages.GAVE_ATTACHMENT.toString()
			                                                   .replace("%attachment%", name)
			                                                   .replace("%amount%", String.valueOf(given))
			                                                   .replace("%player%", target.getName()));
		}
	}

	/** @return how many were handed over, the amount clamped to {@code [1, MAX_AMOUNT]} */
	private static int give(Player player, Attachment attachment, int amount) {
		amount = Math.max(1, Math.min(amount, MAX_AMOUNT));

		ItemStack   sample = attachment.buildItem();
		int         size   = sample.getMaxStackSize();
		ItemStack[] items  = new ItemStack[(amount + size - 1) / size];

		for (int i = 0; i < items.length; i++) {
			items[i] = sample.clone();
			items[i].setAmount(Math.min(amount - i * size, size));
		}

		player.getInventory()
		      .addItem(items)
		      .values()
		      .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
		return amount;
	}

}
