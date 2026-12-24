package org.luckyraven.bartizan.wearable;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.wearable.Wearable;
import org.luckyraven.keystone.persistence.FileHandler;
import org.luckyraven.keystone.persistence.FileManager;
import org.luckyraven.keystone.persistence.config.ConfigIssue;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.Severity;
import org.luckyraven.keystone.testkit.PluginMocks;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression net for the {@code HL} loader rewrite (weapons-roadmap.md gate {@code HL}, §1): loads the bundled
 * {@code items/wearables.yml} through the real {@code NodeReader}/{@code ConfigReport} pipeline and asserts zero
 * issues, plus one registered wearable per top-level entry (mirrors {@code WeaponAddonTest}). Also covers a
 * {@code Sets}/{@code Attributes}/{@code Effects_While_Worn} fixture and the missing/invalid {@code Material}
 * warning path. Runtime set-bonus/trait resolution is covered by {@code WearableServiceTest}, not
 * here — this class only pins what the loader produces from YAML.
 */
class WearableAddonTest {

	@TempDir
	Path tempDir;

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	@Test
	@DisplayName("the bundled wearables.yml loads through the real loader with zero ConfigReport issues")
	void bundledWearablesYaml_loadsWithoutConfigErrors() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		File wearablesFile = copyResourceToTempDir("items/wearables.yml");
		fileManager.addFile(new FileHandler(plugin, wearablesFile), false);

		List<String>  registeredPermissions = new ArrayList<>();
		WearableAddon addon                 = new WearableAddon(registeredPermissions::add, fileManager, null);

		ConfigReport report = addon.load();

		assertTrue(report.issues().isEmpty(), "wearables.yml produced ConfigReport issues:\n" + reportIssues(report));

		int expectedEntries = countTopLevelWearableKeys(wearablesFile);
		assertEquals(expectedEntries, addon.getWearables().size(),
		             "one registered wearable expected per bundled top-level entry (excluding Sets:)");
		assertEquals(expectedEntries, registeredPermissions.size());

		Wearable hazmatChest = addon.getWearable("hazmat_chest");
		assertNotNull(hazmatChest, "hazmat_chest should be registered");
		assertEquals("hazmat", hazmatChest.getSet());
		assertEquals(3, hazmatChest.getAttributes().size(), "Armor, Armor_Toughness, Knockback_Resistance - update "
				+ "alongside the fixture in wearables.yml");
		assertEquals(List.of("SLOWNESS-60-1"), hazmatChest.getEffectsWhileWorn());
	}

	@Test
	@DisplayName("a Sets/Attributes/Effects_While_Worn fixture parses into the wearables and the set registry")
	void setsAttributesAndEffectsWhileWorn_parseCorrectly() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		writeWearablesFile("""
				fixture_chest:
				   Material: IRON_CHESTPLATE
				   Name: "&7Fixture Chest"
				   Base_Damage_Reduction: 0.1
				   Attributes:
				      Armor: 4.0
				      Knockback_Resistance: 0.1
				   Traits:
				      SEALED: 1
				   Set: fixture
				   Effects_While_Worn:
				      - "SLOWNESS-60-1"

				fixture_helmet:
				   Material: IRON_HELMET
				   Name: "&7Fixture Helmet"
				   Set: fixture

				Sets:
				   fixture:
				      Pieces_2:
				         Traits:
				            SEALED: 2
				         Effects_While_Worn:
				            - "SPEED-60-1"
				""");
		fileManager.addFile(new FileHandler(plugin, tempDir.resolve("items/wearables.yml").toFile()), false);

		WearableAddon addon  = new WearableAddon(ignored -> {
		}, fileManager, null);
		ConfigReport  report = addon.load();

		assertTrue(report.issues().isEmpty(), reportIssues(report));

		Wearable chest = addon.getWearable("fixture_chest");
		assertNotNull(chest);
		assertEquals("fixture", chest.getSet());
		assertEquals(2, chest.getAttributes().size(), "Armor + Knockback_Resistance");
		assertEquals(1, chest.traitLevel("sealed"));
		assertEquals(List.of("SLOWNESS-60-1"), chest.getEffectsWhileWorn());

		Wearable helmet = addon.getWearable("fixture_helmet");
		assertNotNull(helmet);
		assertEquals("fixture", helmet.getSet());

		WearableService.SetTier tier = setsField(addon).get("fixture").get(2);
		assertNotNull(tier, "Sets.fixture.Pieces_2 should be registered");
		assertEquals(Integer.valueOf(2), tier.traits().get("sealed"));
		assertEquals(List.of("SPEED-60-1"), tier.effectsWhileWorn());
	}

	@Test
	@DisplayName("a missing/invalid Material warns and skips only that entry, everything else still loads")
	void invalidMaterial_warnsAndSkipsOnlyThatEntry() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		writeWearablesFile("""
				good_vest:
				   Material: IRON_CHESTPLATE
				   Name: "&7Good Vest"

				bad_vest:
				   Material: NOT_A_REAL_MATERIAL
				   Name: "&7Bad Vest"

				not_armor:
				   Material: DIRT
				   Name: "&7Not Armor"
				""");
		fileManager.addFile(new FileHandler(plugin, tempDir.resolve("items/wearables.yml").toFile()), false);

		WearableAddon addon  = new WearableAddon(ignored -> {
		}, fileManager, null);
		ConfigReport  report = addon.load();

		assertFalse(report.hasErrors(), reportIssues(report));
		// gate HL review, §6: exactly one wearable.invalid_material warning per invalid entry (bad_vest, not_armor)
		// - markAllKeysTouched() on the abandoned entry must leave no spurious config.unknown_key noise behind it.
		assertEquals(2, report.issues().size(), reportIssues(report));
		assertTrue(report.issues().stream().allMatch(
				           issue -> issue.severity() == Severity.WARNING &&
				                    issue.code().equals("wearable.invalid_material")),
		           "expected only wearable.invalid_material warnings, no unknown_key noise:\n" + reportIssues(report));

		assertNotNull(addon.getWearable("good_vest"));
		assertNull(addon.getWearable("bad_vest"), "an unresolvable Material must skip the entry");
		assertNull(addon.getWearable("not_armor"), "a non-armor Material must skip the entry");
		assertEquals(1, addon.getWearables().size());
	}

	@Test
	@DisplayName("BZ-WE-02: an unrecognised Traits key warns and contributes nothing, for both a wearable's own "
			+ "Traits and a Set tier's Traits (readTraits is shared by both)")
	void unrecognisedTraitsKey_warnsAndContributesNothing() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		writeWearablesFile("""
				typo_vest:
				   Material: IRON_CHESTPLATE
				   Name: "&7Typo Vest"
				   Traits:
				      REINFORCE: 2

				Sets:
				   typo_set:
				      Pieces_2:
				         Traits:
				            REINFORCE: 2
				""");
		fileManager.addFile(new FileHandler(plugin, tempDir.resolve("items/wearables.yml").toFile()), false);

		WearableAddon addon  = new WearableAddon(ignored -> {
		}, fileManager, null);
		ConfigReport  report = addon.load();

		assertFalse(report.hasErrors(), reportIssues(report));
		// one warning from the wearable's own Traits block, one from the Set tier's - both route through the same
		// readTraits guard.
		assertEquals(2, report.issues().size(), reportIssues(report));
		assertTrue(report.issues().stream().allMatch(
				           issue -> issue.severity() == Severity.WARNING &&
				                    issue.code().equals("wearable.unknown_trait")),
		           "expected only wearable.unknown_trait warnings:\n" + reportIssues(report));

		Wearable vest = addon.getWearable("typo_vest");
		assertNotNull(vest);
		assertEquals(0, vest.traitLevel("reinforce"), "the misspelled key must not be stored/contribute");

		WearableService.SetTier tier = setsField(addon).get("typo_set").get(2);
		assertNotNull(tier, "Sets.typo_set.Pieces_2 should still be registered");
		assertEquals(0, tier.traits().getOrDefault("reinforce", 0));
	}

	@Test
	@DisplayName("BZ-WE-09: SWIFT under a Set tier's Traits warns and is dropped - it's a build-time item "
			+ "attribute stamp (appendSwiftAttribute), not a runtime-read trait level, so a Set can't grant it")
	void swiftUnderSetTier_warnsAndDropped() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		writeWearablesFile("""
				swift_vest:
				   Material: IRON_CHESTPLATE
				   Name: "&7Swift Vest"
				   Set: swift_set

				Sets:
				   swift_set:
				      Pieces_1:
				         Traits:
				            SWIFT: 2
				            SEALED: 1
				""");
		fileManager.addFile(new FileHandler(plugin, tempDir.resolve("items/wearables.yml").toFile()), false);

		WearableAddon addon  = new WearableAddon(ignored -> {
		}, fileManager, null);
		ConfigReport  report = addon.load();

		assertFalse(report.hasErrors(), reportIssues(report));
		assertEquals(1, report.issues().size(), reportIssues(report));
		ConfigIssue issue = report.issues().get(0);
		assertEquals(Severity.WARNING, issue.severity());
		assertEquals("wearable.inert_set_trait", issue.code(), reportIssues(report));

		WearableService.SetTier tier = setsField(addon).get("swift_set").get(1);
		assertNotNull(tier, "Sets.swift_set.Pieces_1 should still be registered");
		assertEquals(0, tier.traits().getOrDefault("swift", 0), "SWIFT must be dropped from the Set tier");
		assertEquals(Integer.valueOf(1), tier.traits().get("sealed"),
		            "an unrelated trait key in the same Traits block must be unaffected");
	}

	@Test
	@DisplayName("H23 (T-23): an Extra_Tags name Keystone cannot store is reported at load and skipped; the other "
	             + "tags still work")
	void unstorableExtraTagName_warnsAndSkipsOnlyThatTag() throws Exception {
		JavaPlugin  plugin      = PluginMocks.plugin(tempDir);
		FileManager fileManager = new FileManager(plugin);

		// an empty name cannot reach here (Bukkit's YAML refuses it); a name over 246 characters once encoded can -
		// each capital letter encodes to two characters.
		String tooLong     = "a".repeat(300);
		String tooLongOnce = "Ab".repeat(83); // 166 characters, 249 encoded
		writeWearablesFile("""
				pack:
				   Material: IRON_CHESTPLATE
				   Name: "&7Pack"
				   Extra_Tags:
				      fuel: 100
				      %s: 5
				      %s: 7
				      Sounds:
				         Start: "x"
				""".formatted(tooLong, tooLongOnce));
		fileManager.addFile(new FileHandler(plugin, tempDir.resolve("items/wearables.yml").toFile()), false);

		WearableAddon addon  = new WearableAddon(ignored -> {
		}, fileManager, null);
		ConfigReport  report = addon.load();

		assertFalse(report.hasErrors(), reportIssues(report));
		List<ConfigIssue> nameIssues = report.issues().stream()
		                                     .filter(issue -> issue.code().equals("wearable.extra_tag_name"))
		                                     .toList();
		assertEquals(2, nameIssues.size(), reportIssues(report));
		assertTrue(nameIssues.stream().allMatch(issue -> issue.severity() == Severity.WARNING));
		assertTrue(nameIssues.stream().allMatch(issue -> issue.render().contains("'pack'")),
		           "the warning names the wearable:\n" + reportIssues(report));

		Wearable pack = addon.getWearable("pack");
		assertNotNull(pack);
		assertEquals(100, pack.extraTags().get("fuel"));
		assertTrue(pack.extraTags().containsKey("Sounds"));
		assertFalse(pack.extraTags().containsKey(tooLongOnce));
		assertFalse(pack.extraTags().containsKey(tooLong));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, NavigableMap<Integer, WearableService.SetTier>> setsField(WearableAddon addon)
			throws Exception {
		Field field = WearableService.class.getDeclaredField("sets");
		field.setAccessible(true);
		return (Map<String, NavigableMap<Integer, WearableService.SetTier>>) field.get(addon);
	}

	private static String reportIssues(ConfigReport report) {
		return report.issues().stream().map(ConfigIssue::render).collect(Collectors.joining("\n"));
	}

	private void writeWearablesFile(String yaml) throws IOException {
		File file = tempDir.resolve("items/wearables.yml").toFile();
		Files.createDirectories(file.getParentFile().toPath());
		Files.writeString(file.toPath(), yaml);
	}

	private static int countTopLevelWearableKeys(File wearablesFile) throws IOException {
		List<String> lines = Files.readAllLines(wearablesFile.toPath());
		int          count = 0;
		for (String line : lines) {
			if (line.matches("^[A-Za-z_][A-Za-z0-9_]*:\\s*$") && !line.equalsIgnoreCase("Sets:")) count++;
		}
		return count;
	}

	private File copyResourceToTempDir(String resourcePath) throws IOException {
		File destination = tempDir.resolve(resourcePath).toFile();
		Files.createDirectories(destination.getParentFile().toPath());

		try (InputStream in = WearableAddonTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
			Objects.requireNonNull(in, resourcePath + " is not on the test classpath");
			Files.copy(in, destination.toPath());
		}
		return destination;
	}

}
