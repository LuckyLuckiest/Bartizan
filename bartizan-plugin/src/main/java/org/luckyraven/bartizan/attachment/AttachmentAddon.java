package org.luckyraven.bartizan.attachment;

import lombok.CustomLog;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.file.DeliveredFiles;
import org.luckyraven.bartizan.file.WeaponLoader;
import org.luckyraven.keystone.bean.BeanLifecycle;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.Severity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/** All attachments of the server, one file each in {@code plugins/Bartizan/attachment}. */
@CustomLog
public final class AttachmentAddon implements BeanLifecycle {

	private static final String FOLDER = "attachment";

	private final Path        dataFolder;
	private final WeaponAddon weapons;
	// what /bartizan reload shows the player who typed it
	@Getter
	private final List<String> problems = new ArrayList<>();

	// changed in one step and never cleared: placeholders read it off the main thread
	private volatile Map<String, Attachment> attachments = Map.of();

	/** @param weapons has to be loaded before this one, because a file names the guns it fits */
	public AttachmentAddon(Path dataFolder, WeaponAddon weapons) {
		this.dataFolder = dataFolder;
		this.weapons    = weapons;
	}

	public Optional<Attachment> get(@Nullable String name) {
		return name == null ? Optional.empty() : Optional.ofNullable(attachments.get(name));
	}

	public Collection<Attachment> all() {
		return attachments.values();
	}

	@Override
	public void onInitialize(boolean firstLoad) {
		new DeliveredFiles(dataFolder, WeaponLoader::shipped).deliver(FOLDER, WeaponLoader.shippedFiles(FOLDER));
		load();
	}

	void load() {
		Map<String, Attachment> read  = new TreeMap<>();
		Map<String, Path>       owner = new HashMap<>();

		problems.clear();
		for (Path file : files()) {
			ConfigReport report = new ConfigReport();
			String       name   = AttachmentFile.nameOf(file);
			Path         first  = owner.putIfAbsent(name, file);
			if (first != null) {
				report.add(Severity.ERROR, null, "", file.getFileName() + " and " + first.getFileName() +
				                                     " have the same name. Only " + first.getFileName() + " counts.",
				           "attachment.same_name");
			} else {
				Attachment attachment = AttachmentFile.read(file, weapons::getWeapon, report);
				if (attachment != null) read.put(name, attachment);
			}
			report.issues().forEach(issue -> problems.add(WeaponAddon.chatLine(issue)));
			if (!report.isEmpty()) report.log(log);
		}
		attachments = Collections.unmodifiableMap(read); // sorted, for lists and tab completion
		log.debug("{} attachment(s) loaded", read.size());
	}

	private List<Path> files() {
		Path folder = dataFolder.resolve(FOLDER);
		if (!Files.isDirectory(folder)) return List.of();

		try (Stream<Path> files = Files.list(folder)) {
			return files.filter(Files::isRegularFile)
			            .filter(file -> file.getFileName().toString().matches("(?i).*\\.ya?ml"))
			            .filter(file -> !file.getFileName().toString().matches("(?i).*-old( \\(\\d+\\))?\\.ya?ml"))
			            .sorted()
			            .toList();
		} catch (IOException exception) {
			log.warn("The folder {} could not be read: {}", folder, exception.getMessage());
			return List.of();
		}
	}

}
