package org.luckyraven.bartizan.attachment;

import com.cryptomorin.xseries.XMaterial;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.ScopeData;
import org.luckyraven.bartizan.api.weapon.dto.ScopeType;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.StatChange;
import org.luckyraven.bartizan.api.weapon.stats.StatChange.Op;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NullNode;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.ScalarNode;
import org.luckyraven.keystone.persistence.config.Severity;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads one file of the folder {@code attachment}. A mistake leaves only this attachment out, and the line in the
 * console says the file, the line and what is wrong.
 */
final class AttachmentFile {

	private static final String NIGHT_VISION = "Night_Vision";
	private static final String NOT_LOADED   = " This attachment was not loaded.";

	/** Numbers an attachment can change. The others sit on the item or in the hand and do not follow yet. */
	private static final Set<GunStat> CHANGEABLE = EnumSet.complementOf(EnumSet.of(GunStat.MAGAZINE,
	                                                                               GunStat.MOVE_SPEED));
	/** Keys of the magazines and the silencer: the file stays, the line does nothing yet. */
	private static final Set<String>  LATER      = Set.of("magazine", "move_speed", "players_hear", "police_hear",
	                                                      "shots", "muzzle_flash");

	private final String                   name;
	private final Function<String, Weapon> guns;
	private final ConfigReport             report;
	private boolean                        broken;

	private AttachmentFile(String name, Function<String, Weapon> guns, ConfigReport report) {
		this.name   = name;
		this.guns   = guns;
		this.report = report;
	}

	/** The name an attachment has everywhere: a command argument is one word, and item texts are in lower case. */
	static String nameOf(Path file) {
		return file.getFileName().toString().replaceFirst("(?i)\\.ya?ml$", "").trim().toLowerCase(Locale.ROOT)
		           .replace(' ', '_');
	}

	/** @return {@code null} when the file cannot be used; the report says why */
	@Nullable
	static Attachment read(Path file, Function<String, Weapon> guns, ConfigReport report) {
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			MappingNode root = new ConfigParser().parse(file, reader, report).root();
			return report.hasErrors() ? null : new AttachmentFile(nameOf(file), guns, report).read(root);
		} catch (IOException exception) {
			report.add(Severity.ERROR, null, file.getFileName().toString(), "could not be read: " + exception.getMessage(),
			           "attachment.unreadable");
			return null;
		}
	}

	@Nullable
	private Attachment read(MappingNode rootNode) {
		NodeReader  root  = NodeReader.of(rootNode, report);
		MappingNode block = root.get("Information").asMapping().orNull();
		if (block == null) {
			wrong(rootNode, "Information", "this block is missing.");
			return null;
		}
		NodeReader about = NodeReader.of(block, report);
		String     title = about.get("Name").asString().orDefault(name);
		Material   look  = material(about);

		String          placeText = root.get("Place").asString().orNull();
		AttachmentPlace place     = AttachmentPlace.of(placeText).orElse(null);
		if (place == null) {
			wrong(at(root, "Place"), "Place", (placeText == null ? "this line is missing." : "there is no place '" +
			                                                                                placeText + "'.") +
			                                  " Places: muzzle, sight, grip, magazine.");
		}

		List<StatChange> changes     = new ArrayList<>();
		Boolean          nightVision = changes(root, changes);
		boolean          zooms       = changes.stream().anyMatch(change -> change.stat() == GunStat.ZOOM);
		Set<String>      fits        = fits(root, zooms, nightVision != null);
		if (broken || place == null || look == null) return null;

		return new Attachment(name, place, fits, look, title,
		                      about.get("Lore").asList().ofStrings().orEmpty(),
		                      BartizanChatUtil.color(about.get("Gun_Line").asString().orDefault("")),
		                      about.get("Custom_Model_Data").asInt().min(0).orDefault(0),
		                      about.get("Gun_Custom_Model_Data").asInt().min(0).orDefault(0), changes, nightVision);
	}

	@Nullable
	private Material material(NodeReader about) {
		String   text     = about.get("Material").asString().orNull();
		Material material = text == null ? null : XMaterial.matchXMaterial(text).map(XMaterial::get).orElse(null);
		if (material == null) {
			wrong(at(about, "Material"), "Information.Material",
			      text == null ? "this line is missing." : "this server has no material '" + text + "'.");
			return null;
		}
		// the server would build it, eat it, burn it or wear it out, and the attachment would be gone
		if (material.isAir() || !material.isItem() || material.isBlock() || material.isEdible() || material.isFuel() ||
		    material.getMaxDurability() > 0) {
			wrong(at(about, "Material"), "Information.Material",
			      text + " cannot be used: no block, food, fuel or tool, because the game would use it up.");
			return null;
		}
		return material;
	}

	/** Fills {@code changes} and returns what the file says about night vision. */
	@Nullable
	private Boolean changes(NodeReader root, List<StatChange> changes) {
		ConfigNode lines = root.get("Changes").node();
		if (lines == null || lines instanceof NullNode) return null;
		if (!(lines instanceof MappingNode block)) {
			wrong(lines, "Changes", "the numbers stand below it, each on its own line, without a dash.");
			return null;
		}

		Boolean nightVision = null;
		for (Map.Entry<String, ConfigNode> entry : block.entries().entrySet()) {
			String     key  = entry.getKey();
			ConfigNode node = entry.getValue();
			GunStat    stat = stat(key);
			if (LATER.contains(key.toLowerCase(Locale.ROOT))) {
				warn(node, "Changes." + key, "an attachment cannot change this yet. The line does nothing.");
				continue;
			}
			if (stat == null && !key.equalsIgnoreCase(NIGHT_VISION)) {
				wrong(node, "Changes." + key, "there is no number '" + key + "'. You can use: " + String.join(", ", keys()) +
				                              ".");
				continue;
			}

			Map<String, ConfigNode> ways = node instanceof MappingNode below ? below.entries() : Map.of();
			if (ways.size() != 1) {
				wrong(node, "Changes." + key, "exactly one of the lines Add, Multiply or Set is needed below it.");
				continue;
			}
			Map.Entry<String, ConfigNode> way  = ways.entrySet().iterator().next();
			String                        text = way.getValue() instanceof ScalarNode scalar ? scalar.value().trim() : "";
			String                        path = "Changes." + key + "." + way.getKey();
			if (stat == null) {
				if (way.getKey().equalsIgnoreCase("Set") && text.matches("(?i)true|false")) {
					nightVision = Boolean.parseBoolean(text);
				} else wrong(way.getValue(), path, "night vision needs the line Set with true or false.");
				continue;
			}

			Op     op    = op(way.getKey());
			Double value = number(text);
			if (op == null) wrong(way.getValue(), path, "there is no '" + way.getKey() + "'. Use Add, Multiply or Set.");
			else if (value == null) wrong(way.getValue(), path, "\"" + text + "\" is not a number.");
			else changes.add(new StatChange(stat, op, value));
		}
		return nightVision;
	}

	private Set<String> fits(NodeReader root, boolean zooms, boolean nightVision) {
		List<String> names = root.get("Fits").asList().ofStrings().orEmpty();
		if (names.isEmpty()) wrong(at(root, "Fits"), "Fits", "name at least one gun here.");

		Set<String> fits = new LinkedHashSet<>();
		for (String text : names) {
			String gun = text.trim().toLowerCase(Locale.ROOT);
			if (!(guns.apply(gun) instanceof GunWeapon weapon)) {
				warn(at(root, "Fits"), "Fits", "there is no gun '" + text + "'. The other guns still count.");
				continue;
			}
			ScopeData scope = weapon.getScopeData();
			if ((zooms || nightVision) && scope == null) {
				warn(at(root, "Fits"), "Fits", "'" + text + "' cannot aim, so this does nothing on it. It is left out.");
			} else if (zooms && scope.getType() == ScopeType.SPYGLASS) {
				warn(at(root, "Fits"), "Fits", "'" + text + "' has the fixed zoom of a spyglass, so Zoom does nothing on it. " +
				                               "It is left out.");
			} else fits.add(gun);
		}
		return fits;
	}

	@Nullable
	private static GunStat stat(String key) {
		return CHANGEABLE.stream().filter(stat -> stat.getKey().equalsIgnoreCase(key)).findFirst().orElse(null);
	}

	private static List<String> keys() {
		List<String> keys = new ArrayList<>(CHANGEABLE.stream().map(GunStat::getKey).toList());
		keys.add(NIGHT_VISION);
		return keys;
	}

	@Nullable
	private static Op op(String text) {
		for (Op op : Op.values()) if (op.name().equalsIgnoreCase(text)) return op;
		return null;
	}

	@Nullable
	private static Double number(String text) {
		try {
			double value = Double.parseDouble(text);
			return Double.isFinite(value) ? value : null;
		} catch (NumberFormatException exception) {
			return null;
		}
	}

	private static ConfigNode at(NodeReader reader, String key) {
		ConfigNode node = reader.get(key).node();
		return node != null ? node : reader.mapping();
	}

	private void wrong(ConfigNode node, String path, String message) {
		broken = true;
		report.add(Severity.ERROR, node.location(), path, message + NOT_LOADED, "attachment.wrong");
	}

	private void warn(ConfigNode node, String path, String message) {
		report.add(Severity.WARNING, node.location(), path, message, "attachment.ignored");
	}

}
