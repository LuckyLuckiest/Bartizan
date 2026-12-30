package org.luckyraven.bartizan.configuration.parser;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.api.weapon.sound.SoundLayer;
import org.luckyraven.bartizan.api.weapon.sound.SoundMoment;
import org.luckyraven.bartizan.api.weapon.sound.SoundSheet;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;
import org.luckyraven.keystone.persistence.config.ConfigParser;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.NodeReader;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("sounds.yml and the Sound block of a weapon")
class SoundFileTest {

	private final ConfigReport report = new ConfigReport();

	@AfterEach
	void forget() {
		SoundFile.forget();
	}

	private SoundSheet read(GunClass kind, String... lines) {
		NodeReader file = NodeReader.of(new ConfigParser().parse(Path.of("gun.yml"), new StringReader(
				"Name: gun\n" + String.join("\n", lines) + "\n"), report).root(), report);
		return SoundFile.read(file, kind, report);
	}

	private List<String> codes() {
		return report.issues().stream().map(issue -> issue.code()).filter(code -> code.startsWith("sounds.")).toList();
	}

	@Test
	@DisplayName("the shipped file has no mistake, and a gun without a Sound block has the sounds of its class")
	void shipped() {
		SoundFile.load(null, report);
		SoundSheet rifle = read(GunClass.RIFLE), sniper = read(GunClass.SNIPER), knife = read(null);
		assertEquals(List.of(), codes());
		assertEquals(160, rifle.getHeardBlocks());
		assertEquals(256, sniper.getHeardBlocks());
		assertTrue(rifle.layers(SoundMoment.SHOT).size() >= 2);
		assertEquals(List.of(), knife.layers(SoundMoment.SHOT));
		assertTrue(!knife.layers(SoundMoment.HIT).isEmpty());
	}

	@Test
	@DisplayName("one changed line changes one line; none takes a sound away; Set takes another class")
	void lineByLine() {
		SoundLayer normal = read(GunClass.RIFLE).layers(SoundMoment.SHOT).get(0);
		SoundSheet mine   = read(GunClass.RIFLE, "Sound:", "   Shot:", "      Bang:", "         Pitch: 0.9", "   Hit:",
		                         "      Ding:", "         Sound: none");
		assertEquals(new SoundLayer(normal.sound(), normal.volume(), 0.9F, normal.after()), mine.layers(SoundMoment.SHOT).get(0));
		assertEquals(List.of(), mine.layers(SoundMoment.HIT));
		assertEquals(256, read(GunClass.RIFLE, "Sound:", "   Set: Sniper").getHeardBlocks());
		assertEquals(List.of(), codes());
	}

	@Test
	@DisplayName("the old blocks are still read: Default_Sound for everybody, Custom_Sound for the pack")
	void oldBlocks() {
		SoundSheet old = read(null, "Shoot:", "   Sound:", "      Default_Sound:", "         Sound: ENTITY_GENERIC_EXPLODE",
		                      "         Volume: 1.3", "      Custom_Sound:", "         Sound: sound.gta.shot", "Reload:",
		                      "   Sound:", "      Default_Sound_Before:", "         Sound: BLOCK_CHEST_OPEN");
		assertEquals(List.of(new SoundLayer("ENTITY_GENERIC_EXPLODE", 1, 1, 0)), old.layers(SoundMoment.SHOT));
		assertNotNull(old.pack(SoundMoment.SHOT));
		assertNull(old.pack(SoundMoment.RELOAD_START));
		assertEquals(List.of("BLOCK_CHEST_OPEN"),
		             old.layers(SoundMoment.RELOAD_START).stream().map(SoundLayer::sound).toList());
	}

	@Test
	@DisplayName("a wrong sound, moment or class is named and the rest still plays")
	void mistakes() {
		SoundSheet sheet = read(GunClass.RIFLE, "Sound:", "   Set: Cannon", "   Boom:", "      A:", "         Sound: X", "   Shot:",
		                        "      Bang:", "         Sound: ENTITY_NOTHING_AT_ALL");
		assertTrue(codes().containsAll(List.of("sounds.unknown_class", "sounds.unknown_moment", "sounds.unknown_sound")),
		           codes()::toString);
		assertEquals(1, sheet.layers(SoundMoment.SHOT).size());
	}

	@Test
	@DisplayName("the owner's sounds.yml lies over the one in the jar")
	void ownersFile(@TempDir Path folder) throws Exception {
		Path file = folder.resolve("sounds.yml");
		Files.writeString(file, "Rifle:\n   Heard_Blocks: 40\nCannon:\n   Heard_Blocks: 1\n");
		SoundFile.load(file, report);
		SoundSheet rifle = read(GunClass.RIFLE);
		assertEquals(40, rifle.getHeardBlocks());
		assertTrue(rifle.layers(SoundMoment.SHOT).size() >= 2);
		assertEquals(List.of("sounds.unknown_class"), codes());
	}

}
