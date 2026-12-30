package org.luckyraven.bartizan.command;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.util.TrackingRange;
import org.luckyraven.keystone.persistence.FileHandler;
import org.luckyraven.keystone.testkit.PluginMocks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WeaponInfoAndProblemsTest {

	@TempDir
	Path tempDir;

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private GunWeapon gun(String name, String stats) throws Exception {
		AmmunitionManager ammunition = new AmmunitionManager();
		JavaPlugin        plugin     = PluginMocks.plugin(tempDir);
		Path              file       = tempDir.resolve("weapon/" + name + ".yml");
		Files.createDirectories(file.getParent());
		Files.writeString(file, "Class: Rifle\nInformation:\n   Name: \"&8Night Hawk\"\n   Material: IRON_PICKAXE\n"
		                        + "Stats:\n" + stats);
		WeaponAddon addon  = new WeaponAddon(null);
		FileHandler handle = new FileHandler(plugin, file.toFile());
		handle.create(false);
		addon.registerWeapon(ammunition, handle);
		return (GunWeapon) addon.getWeapon(name);
	}

	@Test
	void numbersOfTheClassAreKnown() throws Exception {
		GunWeapon gun = gun("hawk", "   Damage: 3.5\n   Range: oops\n");

		assertEquals("3.5", gun.getStatNumbers().get("Stats.Damage"));
		assertFalse(gun.getClassValues().contains("Stats.Damage"));
		assertTrue(gun.getStatNumbers().containsKey("Stats.Spread.Standing"));
		assertTrue(gun.getClassValues().contains("Stats.Spread.Standing"));
		assertTrue(gun.getClassValues().contains("Stats.Range"), "a wrong value is the class value");
	}

	@Test
	void killsCountArmourAndBurstPauses() throws Exception {
		GunWeapon auto = gun("auto", "   Damage: 3\n   Armor_Piercing: 0\n   Fire_Rate: 600\n");
		// 20 / 3 = 7 hits, 6 pauses of 2 ticks
		assertEquals(7, WeaponInfoCommand.hits(auto, 0));
		assertEquals(0.6, WeaponInfoCommand.seconds(auto, 7), 1e-9);
		// 15 armour: g = 15 - 3 / 2 = 13.5, 3 * (1 - 13.5 / 25) = 1.38 a hit
		assertEquals(15, WeaponInfoCommand.hits(auto, 15));

		GunWeapon pellets = gun("pellets", "   Damage: 3\n   Pellets: 4\n   Armor_Piercing: 0\n");
		assertEquals(2, WeaponInfoCommand.hits(pellets, 0), "all pellets are one shot");

		GunWeapon burst = gun("burst", "   Damage: 3\n   Fire_Rate: 600\n   Burst: 3\n");
		burst.setCurrentSelectiveFire(org.luckyraven.bartizan.api.weapon.SelectiveFire.BURST);
		// hit 7 is the first round of the third burst, a burst starts every (3 + 2) * 2 ticks
		assertEquals(1.0, WeaponInfoCommand.seconds(burst, 7), 1e-9);
	}

	@Test
	void trackingLineNamesTheLongestGun() throws Exception {
		List<GunWeapon> guns     = List.of(gun("near", "   Range: 60\n"), gun("far", "   Range: 120\n"));
		String          template = "%seen% %gun% %reach% %set%";

		assertEquals("48 Night Hawk 120 128", TrackingRange.line(48, guns, template));
		assertNull(TrackingRange.line(128, guns, template));
		assertNull(TrackingRange.line(0, guns, template), "nothing to say when the value cannot be read");
	}

	@Test
	void chatShowsFiveProblems() {
		List<String> problems = List.of("1", "2", "3", "4", "5", "6", "7");

		assertEquals(List.of("1", "2", "3", "4", "5", "%count% more".replace("%count%", "2")),
		             ReloadCommand.chatLines(problems, "%count% more"));
		assertEquals(List.of("1"), ReloadCommand.chatLines(List.of("1"), "%count% more"));
	}

}
