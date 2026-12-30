package org.luckyraven.bartizan.configuration.parser;

import org.bukkit.configuration.InvalidConfigurationException;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NodeReader;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A gun file laid over the block of its {@code Class}. The classes stand in {@code gun_classes.yml} inside the jar,
 * they are never copied to the server.
 *
 * @param own what the file itself says
 * @param classBlock what its class says
 * @param merged both together, key by key; every value keeps its own file and line for error messages
 */
public record GunFile(GunClass kind, MappingNode own, MappingNode classBlock, MappingNode merged) {

	private static final String RESOURCE = "gun_classes.yml";

	/** @return {@code null} when the file has no {@code Class} line, so it is not a gun */
	@Nullable
	public static GunFile read(NodeReader file, String fileName) throws InvalidConfigurationException {
		String name = file.get("Class").asString().orNull();
		if (name == null) return null;

		GunClass kind = GunClass.fromKey(name).orElseThrow(() -> new InvalidConfigurationException(
				fileName + ".yml at Class | there is no class '" + name + "'. " + classes() + " This gun was not loaded."));

		// the merged block is read from now on, and reports the unknown keys of this file
		file.markAllKeysTouched();

		MappingNode classBlock = layOver((MappingNode) Blocks.ALL.get("Common"),
		                                 (MappingNode) Blocks.ALL.get(kind.getKey()));
		return new GunFile(kind, file.mapping(), classBlock, layOver(classBlock, file.mapping()));
	}

	public static String classes() {
		return "Classes: " + Arrays.stream(GunClass.values()).map(GunClass::getKey).collect(Collectors.joining(", ")) + ".";
	}

	/** A block of the file wins key by key. A list or a value is replaced as a whole. */
	static MappingNode layOver(MappingNode below, MappingNode above) {
		Map<String, ConfigNode> entries = new LinkedHashMap<>(below.entries());
		above.entries().forEach((key, value) -> entries.merge(key, value, (low, high) ->
				low instanceof MappingNode lowBlock && high instanceof MappingNode highBlock ? layOver(lowBlock, highBlock)
				                                                                             : high));
		return new MappingNode(entries, above.location(), above.path());
	}

	/** Read once, on the first gun. */
	private static final class Blocks {

		private static final MappingNode ALL = load();

		private static MappingNode load() {
			try (InputStream stream = GunFile.class.getClassLoader().getResourceAsStream(RESOURCE);
			     InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
				return new ConfigParser().parse(Path.of(RESOURCE), reader, new ConfigReport()).root();
			} catch (IOException exception) {
				throw new UncheckedIOException(exception);
			}
		}

	}

}
