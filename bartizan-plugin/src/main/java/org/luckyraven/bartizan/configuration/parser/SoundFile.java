package org.luckyraven.bartizan.configuration.parser;

import com.cryptomorin.xseries.XSound;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.sound.SoundLayer;
import org.luckyraven.bartizan.api.weapon.sound.SoundMoment;
import org.luckyraven.bartizan.api.weapon.sound.SoundSheet;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.ScalarNode;
import org.luckyraven.keystone.persistence.config.Severity;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code sounds.yml} and the {@code Sound:} block of a weapon file. The sheet of a weapon is laid together from
 * {@code Base}, the block of its class and its own block; the later one wins, line by line.
 */
public final class SoundFile {

	public static final  String NAME       = "sounds.yml";
	private static final String PACK       = "Pack";
	private static final int    MAX_LAYERS = 4;

	/** the old sound blocks: where the sound stood, and the moment it belongs to now */
	private static final Map<String, SoundMoment> OLD = new LinkedHashMap<>();

	static {
		for (String block : List.of("Shoot", "Throw", "Attack")) {
			OLD.put(block + ".Sound.Default_Sound", SoundMoment.SHOT);
			OLD.put(block + ".Sound.Custom_Sound", SoundMoment.SHOT);
			OLD.put(block + ".Sound.Empty_Default_Sound", SoundMoment.EMPTY);
			OLD.put(block + ".Sound.Empty_Custom_Sound", SoundMoment.EMPTY);
			OLD.put(block + ".Sound.Flyby_Default_Sound", SoundMoment.PASS);
			OLD.put(block + ".Sound.Flyby_Custom_Sound", SoundMoment.PASS);
			OLD.put(block + ".Sound.Impact_Default_Sound", SoundMoment.IMPACT);
			OLD.put(block + ".Sound.Impact_Custom_Sound", SoundMoment.IMPACT);
		}
		OLD.put("Reload.Sound.Default_Sound_Before", SoundMoment.RELOAD_START);
		OLD.put("Reload.Sound.Default_Sound_After", SoundMoment.RELOAD_END);
		OLD.put("Reload.Sound.Custom_Sound.Start", SoundMoment.RELOAD_START);
		OLD.put("Reload.Sound.Custom_Sound.Mid", SoundMoment.RELOAD_INSERT);
		OLD.put("Reload.Sound.Custom_Sound.End", SoundMoment.RELOAD_END);
		OLD.put("Scope.Sound.Default_Sound", SoundMoment.AIM_IN);
		OLD.put("Scope.Sound.Custom_Sound", SoundMoment.AIM_IN);
	}

	private static MappingNode blocks;

	private SoundFile() {
	}

	/** Reads the owner's file over the one in the jar, so a line that was deleted has its normal value. */
	public static void load(@Nullable Path file, ConfigReport report) {
		blocks = shipped();
		if (file == null || !Files.isRegularFile(file)) return;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			blocks = GunFile.layOver(blocks, new ConfigParser().parse(file, reader, report).root());
		} catch (IOException exception) {
			report.add(Severity.ERROR, blocks.location(), NAME, "could not be read: " + exception.getMessage(),
			           "sounds.unreadable");
		}
		for (String key : blocks.entries().keySet()) {
			if (key.equals("Base") || GunClass.fromKey(key).isPresent()) sheet(blocks.get(key), report);
			else report.add(Severity.WARNING, blocks.get(key).location(), key,
			                "there is no class '" + key + "'. " + GunFile.classes(), "sounds.unknown_class");
		}
	}

	private static MappingNode shipped() {
		try (InputStream stream = SoundFile.class.getClassLoader().getResourceAsStream(NAME);
		     InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
			return new ConfigParser().parse(Path.of(NAME), reader, new ConfigReport()).root();
		} catch (IOException exception) {
			throw new IllegalStateException(NAME + " is missing in the jar", exception);
		}
	}

	/** @param kind the class of the gun, {@code null} for every other weapon */
	public static SoundSheet read(NodeReader weapon, @Nullable GunClass kind, ConfigReport report) {
		if (blocks == null) load(null, report);

		MappingNode own = weapon.get("Sound").asMapping().orNull();
		String      set = own != null && own.get("Set") instanceof ScalarNode scalar ? scalar.value() : null;
		if (set != null) {
			Optional<GunClass> other = GunClass.fromKey(set);
			if (other.isPresent()) kind = other.get();
			else report.add(Severity.WARNING, own.get("Set").location(), "Sound.Set",
			                "there is no class '" + set + "'. " + GunFile.classes(), "sounds.unknown_class");
		}

		MappingNode all = (MappingNode) blocks.get("Base");
		if (kind != null && blocks.get(kind.getKey()) instanceof MappingNode block) all = GunFile.layOver(all, block);
		all = GunFile.layOver(all, old(weapon.mapping(), all));
		if (own != null) {
			NodeReader.of(own, report).markAllKeysTouched();
			sheet(own, report); // names the mistakes of this file only
			all = GunFile.layOver(all, own);
		}
		return sheet(all, new ConfigReport());
	}

	/** The old blocks of a file in the new form. An old sound stands alone: it replaces the layers of its moment. */
	private static MappingNode old(MappingNode file, MappingNode below) {
		Map<String, ConfigNode> moments = new LinkedHashMap<>();
		OLD.forEach((path, moment) -> {
			if (!(find(file, path) instanceof MappingNode sound) || sound.get("Sound") == null) return;
			boolean                 pack   = path.contains("Custom_Sound");
			Map<String, ConfigNode> layers = new LinkedHashMap<>();
			if (moments.get(moment.getKey()) instanceof MappingNode before) layers.putAll(before.entries());
			if (!pack && below.get(moment.getKey()) instanceof MappingNode normal) {
				normal.entries().keySet().forEach(name -> layers.putIfAbsent(name, none(sound)));
			}
			layers.put(pack ? PACK : "Main", sound);
			moments.put(moment.getKey(), new MappingNode(layers, sound.location(), sound.path()));
		});
		if (find(file, "Shoot.Sound.Flyby_Range") instanceof ScalarNode range) moments.put("Pass_Blocks", range);
		return new MappingNode(moments, file.location(), file.path());
	}

	private static MappingNode none(MappingNode like) {
		return new MappingNode(Map.of("Sound", new ScalarNode("none", "", like.location(), like.path())), like.location(),
		                       like.path());
	}

	@Nullable
	private static ConfigNode find(MappingNode from, String path) {
		ConfigNode node = from;
		for (String key : path.split("\\.")) {
			if (!(node instanceof MappingNode block)) return null;
			node = block.get(key);
		}
		return node;
	}

	private static SoundSheet sheet(ConfigNode node, ConfigReport report) {
		Map<SoundMoment, List<SoundLayer>> layers = new EnumMap<>(SoundMoment.class);
		Map<SoundMoment, SoundLayer>       pack   = new EnumMap<>(SoundMoment.class);
		if (!(node instanceof MappingNode block)) return SoundSheet.SILENT;

		NodeReader reader  = NodeReader.of(block, report);
		reader.markAllKeysTouched(); // a wrong moment has its own message below
		double     heard   = reader.get("Heard_Blocks").asDouble().min(0).max(512).orDefault(0D);
		double     pass    = reader.get("Pass_Blocks").asDouble().min(0).max(16).orDefault(0D);
		double     explode = reader.get("Explode_Heard_Blocks").asDouble().min(0).max(512).orDefault(0D);

		block.entries().forEach((key, value) -> {
			if (List.of("Heard_Blocks", "Pass_Blocks", "Explode_Heard_Blocks", "Set").contains(key)) return;
			Optional<SoundMoment> moment = SoundMoment.fromKey(key);
			if (moment.isEmpty() || !(value instanceof MappingNode names)) {
				report.add(Severity.WARNING, value.location(), value.path(), "'" + key + "' is no sound moment",
				           "sounds.unknown_moment");
				return;
			}
			List<SoundLayer> list = new ArrayList<>();
			names.entries().forEach((name, layer) -> {
				SoundLayer sound = layer(name, layer, report);
				if (sound == null) return;
				if (name.equals(PACK)) pack.put(moment.get(), sound);
				else if (list.size() < MAX_LAYERS) list.add(sound);
				else report.add(Severity.WARNING, layer.location(), layer.path(),
				                "a moment has at most " + MAX_LAYERS + " sounds, '" + name + "' is not played",
				                "sounds.too_many");
			});
			layers.put(moment.get(), list);
		});
		return new SoundSheet(layers, pack, heard, pass, explode);
	}

	@Nullable
	private static SoundLayer layer(String name, ConfigNode node, ConfigReport report) {
		if (!(node instanceof MappingNode block)) return null;
		NodeReader reader = NodeReader.of(block, report);
		String     sound  = reader.get("Sound").asString().orNull();
		float      volume = (float) reader.get("Volume").asDouble().min(0).orDefault(1);
		float      pitch  = (float) reader.get("Pitch").asDouble().min(0).orDefault(1);
		int        after  = reader.get("After").asInt().min(0).orDefault(0);
		// a file that changes only the pitch names no sound; the block below it does
		if (sound == null || sound.equalsIgnoreCase("none")) return null;
		if (!name.equals(PACK) && XSound.of(sound).isEmpty()) {
			report.add(Severity.WARNING, block.get("Sound").location(), block.path(),
			           "Minecraft has no sound '" + sound + "'", "sounds.unknown_sound");
			return null;
		}
		return new SoundLayer(sound, Math.min(1, volume), Math.max(0.5F, Math.min(2, pitch)), after);
	}

	/** For tests: forget the file that was read. */
	static void forget() {
		blocks = null;
	}

}
