package org.luckyraven.bartizan.attachment;

import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.luckyraven.bartizan.api.weapon.dto.ScopeType;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.StatChange;
import org.luckyraven.bartizan.api.weapon.stats.StatChange.Op;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("the files of the attachments")
class AttachmentAddonTest {

	private static final String GOOD = """
			Information:
			   Name: "&eTest"
			   Material: SHULKER_SHELL
			   Gun_Line: "&7Test"
			Place: grip
			Fits:
			   - rifle
			Changes:
			   Recoil:
			      Multiply: 0.5
			""";

	@TempDir
	Path tempDir;

	private AttachmentFixture server;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(tempDir, "pistol", "mp5", "rifle", "golden_ak47", "steyr_aug", "revolver",
		                               "shotgun", "scout", "awp", "flare_gun", "knife");
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	@DisplayName("the five shipped files load without a complaint and are what the plan says")
	void shipped() {
		assertEquals(List.of(), server.attachments.getProblems());
		assertEquals(List.of("compensator", "grip", "long_scope", "night_scope", "red_dot"),
		             server.attachments.all().stream().map(Attachment::name).toList());

		Set<String> five = Set.of("pistol", "mp5", "rifle", "golden_ak47", "steyr_aug");
		check("compensator", AttachmentPlace.MUZZLE, plus(five, "scout", "awp"),
		      new StatChange(GunStat.RECOIL, Op.MULTIPLY, 0.7));
		check("red_dot", AttachmentPlace.SIGHT, plus(five, "revolver", "shotgun"),
		      new StatChange(GunStat.SPREAD, Op.MULTIPLY, 0.8));
		check("long_scope", AttachmentPlace.SIGHT, Set.of("rifle", "golden_ak47", "steyr_aug"),
		      new StatChange(GunStat.ZOOM, Op.ADD, 1));
		check("night_scope", AttachmentPlace.SIGHT, Set.of("rifle", "golden_ak47", "steyr_aug", "scout", "awp"));
		check("grip", AttachmentPlace.GRIP, Set.of("mp5", "rifle", "golden_ak47", "steyr_aug", "shotgun"),
		      new StatChange(GunStat.RECOIL, Op.MULTIPLY, 0.8));
		assertEquals(true, get("night_scope").nightVision());

		Set<Material> materials = new HashSet<>();
		server.attachments.all().forEach(one -> assertTrue(materials.add(one.material()), one.name()));
	}

	private void check(String name, AttachmentPlace place, Set<String> fits, StatChange... changes) {
		assertEquals(place, get(name).place());
		assertEquals(fits, get(name).fits());
		assertEquals(List.of(changes), get(name).changes());
		assertFalse(get(name).gunLine().isEmpty());
	}

	private static Set<String> plus(Set<String> some, String... more) {
		Set<String> all = new HashSet<>(some);
		all.addAll(List.of(more));
		return all;
	}

	@ParameterizedTest(name = "{1} -> {2}")
	@DisplayName("a mistake leaves only that file out, and the line names the file and the reason")
	@CsvSource(delimiter = '|', value = {
			"Place: grip          | Place: leg             | there is no place 'leg'",
			"Place: grip          | Other: 1               | Place | this line is missing",
			"SHULKER_SHELL        | DIRT                   | no block, food, fuel or tool",
			"SHULKER_SHELL        | COAL                   | no block, food, fuel or tool",
			"SHULKER_SHELL        | APPLE                  | no block, food, fuel or tool",
			"SHULKER_SHELL        | IRON_SWORD             | no block, food, fuel or tool",
			"SHULKER_SHELL        | NO_SUCH_THING          | has no material 'NO_SUCH_THING'",
			"Recoil:              | Kick:                  | there is no number 'Kick'",
			"Multiply: 0.5        | Divide: 2              | there is no 'Divide'",
			"Multiply: 0.5        | Multiply: half         | is not a number",
			"Multiply: 0.5        | Multiply: NaN          | is not a number",
			"Recoil:              | Night_Vision:          | needs the line Set with true or false",
			"- rifle              | []                     | name at least one gun"})
	void mistakes(String old, String wrong, String reason) throws Exception {
		server.write("test.yml", GOOD.replace(old.trim(), wrong.trim()));
		server.attachments.load();

		assertTrue(server.attachments.get("test").isEmpty(), "the wrong one is left out");
		assertEquals(5, server.attachments.all().size(), "the others stay");
		String line = String.join("\n", server.attachments.getProblems());
		assertTrue(line.contains("test.yml") && line.contains(reason) && line.contains("was not loaded"), line);
	}

	@Test
	@DisplayName("two ways for one number, or none")
	void ways() throws Exception {
		server.write("two.yml", GOOD + "      Add: 1\n");
		server.write("none.yml", GOOD.replace("      Multiply: 0.5\n", ""));
		server.attachments.load();

		assertEquals(5, server.attachments.all().size());
		assertEquals(2, server.attachments.getProblems().stream().filter(line -> line.contains("exactly one")).count());
	}

	@Test
	@DisplayName("a list below Changes is a mistake, no Changes at all is fine")
	void changesAsList() throws Exception {
		server.write("list.yml", GOOD.replace("   Recoil:\n      Multiply: 0.5\n", "   - Recoil: 0.5\n"));
		server.write("none.yml", GOOD.substring(0, GOOD.indexOf("Changes:")));
		server.attachments.load();

		assertTrue(server.attachments.get("list").isEmpty());
		assertEquals(List.of(), get("none").changes());
		assertEquals(1, server.attachments.getProblems().size(), server.attachments.getProblems().toString());
		assertTrue(server.attachments.getProblems().get(0).contains("was not loaded"));
	}

	@Test
	@DisplayName("an unknown gun, a knife, or a zoom for a gun that cannot aim: a warning, the other guns still count")
	void guns() throws Exception {
		server.guns.getWeapon("scout").getScopeData().setType(ScopeType.SPYGLASS); // needs 1.17, the test server is 1.16
		server.write("test.yml", GOOD.replace("   - rifle", "   - Rifle\n   - nogun\n   - knife\n   - flare_gun\n   - scout")
		                             .replace("Recoil", "Zoom"));
		server.attachments.load();

		assertEquals(Set.of("rifle"), get("test").fits());
		assertEquals(4, server.attachments.getProblems().size(), server.attachments.getProblems().toString());
	}

	@Test
	@DisplayName("a line for a later version warns and does nothing")
	void later() throws Exception {
		server.write("test.yml", GOOD + "   Magazine:\n      Multiply: 1.5\n   Shots:\n      Set: 100\n");
		server.attachments.load();

		assertEquals(List.of(new StatChange(GunStat.RECOIL, Op.MULTIPLY, 0.5)), get("test").changes());
		assertEquals(2, server.attachments.getProblems().size());
	}

	@Test
	@DisplayName("the name is the file name in lower case with _ for a space; of two with one name the first counts")
	void names() throws Exception {
		server.write("My Grip.yml", GOOD);
		server.write("my_grip.yml", GOOD.replace("0.5", "0.1"));
		server.write("grip-old.yml", GOOD);
		server.attachments.load();

		assertEquals(0.5, get("my_grip").changes().get(0).value());
		assertEquals(6, server.attachments.all().size());
		String line = String.join("\n", server.attachments.getProblems());
		assertTrue(line.contains("My Grip.yml") && line.contains("my_grip.yml"), line);
	}

	@Test
	@DisplayName("a changed number is read by a reload, a deleted file stays deleted")
	void reload() throws Exception {
		server.write("test.yml", GOOD);
		server.attachments.onInitialize(false);
		server.write("test.yml", GOOD.replace("0.5", "0.25"));
		Files.delete(tempDir.resolve("attachment/grip.yml"));
		server.attachments.onInitialize(false);

		assertEquals(0.25, get("test").changes().get(0).value());
		assertTrue(server.attachments.get("grip").isEmpty());
		assertTrue(Files.readString(tempDir.resolve("delivered.txt")).contains("attachment/grip.yml"));
	}

	private Attachment get(String name) {
		return server.attachments.get(name).orElseThrow();
	}

}
