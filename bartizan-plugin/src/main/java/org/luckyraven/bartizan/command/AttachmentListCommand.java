package org.luckyraven.bartizan.command;

import org.bukkit.command.CommandSender;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.bartizan.attachment.Attachment;
import org.luckyraven.bartizan.attachment.AttachmentAddon;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.keystone.command.argument.Argument;
import org.luckyraven.keystone.command.argument.SubArgument;
import org.luckyraven.keystone.datastructure.Tree;
import org.luckyraven.keystone.util.TriConsumer;

import java.util.stream.Collectors;

class AttachmentListCommand extends SubArgument {

	private final AttachmentAddon attachments;

	protected AttachmentListCommand(Bartizan bartizan, Tree<Argument> tree, Argument parent,
	                                AttachmentAddon attachments) {
		super(bartizan, "list", tree, parent);

		this.attachments = attachments;
	}

	@Override
	protected TriConsumer<Argument, CommandSender, String[]> action() {
		return (argument, sender, args) -> {
			sender.sendMessage(BartizanMessages.ATTACHMENT_LIST_HEADER.toString());
			sender.sendMessage(BartizanChatUtil.color(attachments.all()
			                                                     .stream()
			                                                     .map(Attachment::name)
			                                                     .map("&b"::concat)
			                                                     .collect(Collectors.joining("&7, "))));
		};
	}

}
