package org.luckyraven.bartizan.file;

import lombok.CustomLog;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Brings the files we ship to the server and keeps them new, but never touches one the owner changed. The list
 * {@code delivered.txt} holds a fingerprint of every file as it was delivered: a file that still has it was never
 * changed.
 */
@CustomLog
public final class DeliveredFiles {

	private static final String LIST          = "delivered.txt";
	private static final int    SHOWN_CHANGES = 8;

	private final Path                     dataFolder;
	private final Function<String, String> shipped;

	/** @param shipped the text of a file in our jar by its name, such as {@code weapon/rifle.yml} */
	public DeliveredFiles(Path dataFolder, Function<String, String> shipped) {
		this.dataFolder = dataFolder;
		this.shipped    = shipped;
	}

	/** @param names file names in {@code folder}, with their ending */
	public void deliver(String folder, Collection<String> names) {
		try {
			Map<String, String> list = readList();
			// who deletes the whole folder wants everything fresh, not an empty plugin
			if (isEmpty(dataFolder.resolve(folder))) list.keySet().removeIf(name -> name.startsWith(folder + "/"));

			for (String name : names) {
				try {
					deliver(folder.isEmpty() ? name : folder + "/" + name, list);
				} catch (IOException exception) {
					log.warn("{} could not be updated: {}", name, exception.getMessage());
				}
			}
			writeList(list);
		} catch (IOException exception) {
			log.warn("{} could not be read or written: {}", LIST, exception.getMessage());
		}
	}

	private void deliver(String name, Map<String, String> list) throws IOException {
		String text   = Objects.requireNonNull(shipped.apply(name), name);
		String newest = fingerprint(text), known = list.get(name);
		Path   file   = dataFolder.resolve(name), beside = dataFolder.resolve(name + ".new");

		if (Files.notExists(file)) {
			if (known != null) return; // deleted by the owner
			write(file, text);
		} else {
			// not readString: that gives up on a file an old editor saved in another character set
			String theirs = new String(Files.readAllBytes(file), StandardCharsets.UTF_8), now = fingerprint(theirs);

			if (now.equals(newest)) {
				Files.deleteIfExists(beside);
			} else if (isOldLayout(theirs)) {
				Path old = oldName(file);
				Files.move(file, old);
				write(file, text);
				log.info("{} had the old layout. It is now called {}, and the new {} is in its place.", name,
				         old.getFileName(), file.getFileName());
			} else if (now.equals(known)) {
				write(file, text);
				log.info("{} is updated. You had not changed it.", name);
			} else if (!newest.equals(known)) {
				write(beside, text);
				log.info("There is a new {}. You changed yours, so yours stays. The new one lies beside it as {}. {}", name,
				         beside.getFileName(), differences(theirs, text));
			}
		}
		list.put(name, newest);
	}

	/** The gun numbers and the recoil lines of Bartizan 0.7.5 and older. */
	private static boolean isOldLayout(String text) {
		YamlConfiguration yaml = parse(text);
		return yaml != null && (yaml.isSet("Shoot.Projectile.Damage") || Stream.of("Shoot", "Attack", "Throw")
				.anyMatch(part -> yaml.isSet(part + ".Recoil.Amount") || yaml.isSet(part + ".Recoil.Pattern")));
	}

	static String differences(String theirs, String ours) {
		YamlConfiguration mine = parse(theirs), other = parse(ours);
		if (mine == null || other == null) return "Yours cannot be read.";

		TreeSet<String> keys = new TreeSet<>(mine.getKeys(true));
		keys.addAll(other.getKeys(true));

		List<String> changes = new ArrayList<>();
		for (String key : keys) {
			Object a = mine.get(key), b = other.get(key);
			if (a instanceof ConfigurationSection || b instanceof ConfigurationSection || Objects.equals(a, b)) continue;
			changes.add(key + ": yours " + (a == null ? "not set" : a) + ", new " + (b == null ? "not set" : b));
		}
		int more = changes.size() - SHOWN_CHANGES;
		return String.join("; ", more > 0 ? changes.subList(0, SHOWN_CHANGES) : changes) +
		       (more > 0 ? "; and " + more + " more" : "");
	}

	private static YamlConfiguration parse(String text) {
		YamlConfiguration yaml = new YamlConfiguration();
		try {
			yaml.loadFromString(text);
			return yaml;
		} catch (InvalidConfigurationException exception) {
			return null;
		}
	}

	/** A name the folder loader skips, and that is still free. */
	private static Path oldName(Path file) {
		String base = file.getFileName().toString().replaceFirst("\\.yml$", "") + "-old";
		Path   old  = file.resolveSibling(base + ".yml");
		for (int i = 1; Files.exists(old); i++) old = file.resolveSibling(base + " (" + i + ").yml");
		return old;
	}

	private static boolean isEmpty(Path folder) throws IOException {
		if (Files.notExists(folder)) return true;
		try (Stream<Path> files = Files.list(folder)) {
			return files.findAny().isEmpty();
		}
	}

	private static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	/** Line ends do not count, an editor on Windows changes them without being asked. */
	private static String fingerprint(String text) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256")
			                           .digest(text.replace("\r", "").getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash, 0, 16);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private Map<String, String> readList() throws IOException {
		Map<String, String> list = new TreeMap<>();
		Path                file = dataFolder.resolve(LIST);
		if (Files.notExists(file)) return list;

		for (String line : Files.readAllLines(file)) {
			String[] parts = line.split(" ", 2);
			if (!line.startsWith("#") && parts.length == 2) list.put(parts[1].trim(), parts[0]);
		}
		return list;
	}

	private void writeList(Map<String, String> list) throws IOException {
		StringBuilder text = new StringBuilder("# The files Bartizan delivered, so it knows which ones you changed.\n" +
		                                       "# You deleted a file and want it back? Delete its line here and restart.\n");
		list.forEach((name, print) -> text.append(print).append(' ').append(name).append('\n'));
		write(dataFolder.resolve(LIST), text.toString());
	}

}
