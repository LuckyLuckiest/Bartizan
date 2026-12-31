package org.luckyraven.bartizan.command;

import org.bukkit.command.CommandSender;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.bartizan.attachment.AttachmentAddon;
import org.luckyraven.bartizan.command.data.InformationManager;
import org.luckyraven.keystone.bean.command.CommandHandler;
import org.luckyraven.keystone.command.Command;
import org.luckyraven.keystone.command.argument.Argument;

import java.util.List;
import java.util.Map;

/** {@code /bartizan attachment}, usable from console. */
@CommandHandler
public final class AttachmentCommand extends Command {

	private final Bartizan        bartizan;
	private final AttachmentAddon attachments;
	private final HelpInfo        helpInfo;

	public AttachmentCommand(Bartizan bartizan, InformationManager informationManager, AttachmentAddon attachmentAddon) {
		super(bartizan, Bartizan.FULL_PREFIX, "attachment", false);

		this.bartizan    = bartizan;
		this.attachments = attachmentAddon;
		this.helpInfo    = new HelpInfo();

		helpInfo.addAll(informationManager.getCommands().entrySet()
				.stream()
				.filter(entry -> entry.getKey().startsWith("attachment"))
				.sorted(Map.Entry.comparingByKey())
				.map(Map.Entry::getValue)
				.toList());
	}

	@Override
	protected void onExecute(Argument argument, CommandSender commandSender, String[] arguments) {
		help(commandSender, 1);
	}

	@Override
	protected void initializeArguments() {
		getArgument().addAllSubArguments(List.of(
				new AttachmentGiveCommand(bartizan, getArgumentTree(), getArgument(), attachments),
				new AttachmentListCommand(bartizan, getArgumentTree(), getArgument(), attachments)));
	}

	@Override
	protected void help(CommandSender sender, int page) {
		helpInfo.displayHelp(sender, page, "Attachment");
	}

}
