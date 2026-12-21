package org.luckyraven.bartizan.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.bukkit.Material;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.dto.DropoffStep;
import org.luckyraven.bartizan.api.weapon.modifiers.DamageMath;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.keystone.persistence.FileHandler;
import org.luckyraven.keystone.testkit.PluginMocks;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WeaponLoaderBundledNamesTest {

	@TempDir
	Path temp;

	@Test
	void listsOnlyTopLevelWeaponYamlInsideAJar() throws IOException {
		Path jar = temp.resolve("plugin.jar");
		try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
			for (String entry : List.of("weapon/rifle.yml", "weapon/awp.yml", "weapon/README.txt",
			                            "weapon/sub/nested.yml", "items/ammunition.yml")) {
				out.putNextEntry(new JarEntry(entry));
				out.closeEntry();
			}
		}

		assertEquals(List.of("awp", "rifle"), WeaponLoader.bundledWeaponNames(jar.toUri().toURL()));
	}

	@Test
	void listsWeaponYamlInsideAClassesDirectory() throws IOException {
		Files.createDirectories(temp.resolve("weapon"));
		Files.writeString(temp.resolve("weapon/knife.yml"), "");
		Files.writeString(temp.resolve("weapon/notes.md"), "");

		assertEquals(List.of("knife"), WeaponLoader.bundledWeaponNames(temp.toUri().toURL()));
	}

	@Test
	void everyShippedDefaultIsExpected() {
		List<String> names = WeaponLoader.bundledWeaponNames(
				WeaponLoader.class.getProtectionDomain().getCodeSource().getLocation());

		assertEquals(25, names.size(), names.toString());
		assertTrue(names.containsAll(List.of("pistol", "awp", "golden_ak47", "arc_lance", "syringe_gun", "scout")));
	}

	/** The shipped pistol loses damage with distance: 5 under 15 blocks, 4 from 15, 3 from 25 (Distance 30). */
	@Test
	void shippedPistolHasARangeDrop() throws Exception {
		Bartizan bartizan = mock(Bartizan.class);
		when(bartizan.getDataFolder()).thenReturn(temp.toFile());
		when(bartizan.getDescription()).thenReturn(
				new PluginDescriptionFile("Bartizan", "0.6.3-TEST", "org.luckyraven.bartizan.Bartizan"));
		when(bartizan.getResource(anyString())).thenReturn(null);
		doNothing().when(bartizan).saveResource(anyString(), anyBoolean());

		File pistolFile = temp.resolve("weapon/pistol.yml").toFile();
		Files.createDirectories(pistolFile.getParentFile().toPath());
		try (InputStream in = WeaponLoader.class.getResourceAsStream("/weapon/pistol.yml")) {
			Files.write(pistolFile.toPath(), in.readAllBytes());
		}

		AmmunitionManager ammunition = new AmmunitionManager();
		ammunition.register("9mm", new Ammunition("9mm", "&c9mm", Material.GOLD_NUGGET, 0, List.of()));
		WeaponAddon weaponAddon = new WeaponAddon(null);
		JavaPlugin  plugin      = PluginMocks.plugin(temp);
		weaponAddon.registerWeapon(ammunition, new FileHandler(plugin, pistolFile));

		GunWeapon pistol = (GunWeapon) weaponAddon.getWeapon("pistol");
		List<DropoffStep> dropoff = pistol.getDamageData().getDropoff();

		assertEquals(List.of(new DropoffStep(15, -1), new DropoffStep(25, -2)), dropoff);
		assertEquals(0, DamageMath.dropoff(dropoff, 5));
		assertEquals(-1, DamageMath.dropoff(dropoff, 20));
		assertEquals(-2, DamageMath.dropoff(dropoff, 28));
	}

	@Test
	void missingCodeSourceIsEmpty() {
		assertEquals(List.of(), WeaponLoader.bundledWeaponNames(null));
	}
}
