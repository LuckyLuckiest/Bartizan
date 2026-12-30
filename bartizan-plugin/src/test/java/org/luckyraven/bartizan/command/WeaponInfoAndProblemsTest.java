package org.luckyraven.bartizan.command;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.file.BartizanSettings;
import org.luckyraven.bartizan.util.TrackingRange;
import org.luckyraven.keystone.message.MessageProvider;
import org.luckyraven.keystone.persistence.FileHandler;
import org.luckyraven.keystone.testkit.PluginMocks;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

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
	void smallAndScaledNumbersAreShortToRead() throws Exception {
		GunWeapon gun = gun("hawk", "   Damage: 3.5\n");

		assertEquals("0.0002", gun.getStatNumbers().get("Stats.Recoil.Power_Up"));
		assertEquals("2.3333", gun.getStatNumbers().get("Stats.Damage_Far"));
	}

	@Test
	void killTimeCountsTheReloads() throws Exception {
		String stats = "   Damage: 4\n   Armor_Piercing: 0\n   Fire_Rate: 40\n   Magazine: 4\n   Reload_Time: 1\n";

		GunWeapon single = gun("single", stats + "   Reload_One_By_One: true\n");
		// 4 pauses of 1.5 s, the fifth shot needs one round
		assertEquals(7, WeaponInfoCommand.seconds(single, 5), 1e-9);
		assertEquals(22, WeaponInfoCommand.seconds(single, 11), 1e-9);

		GunWeapon whole = gun("whole", stats);
		assertEquals(4.5, WeaponInfoCommand.seconds(whole, 4), 1e-9);
		assertEquals(17, WeaponInfoCommand.seconds(whole, 11), 1e-9, "two full reloads");
	}

	@Test
	void oneHitHasNoTime() throws Exception {
		YamlConfiguration messages = new YamlConfiguration();
		try (InputStream in = getClass().getClassLoader().getResourceAsStream("message/message_en.yml")) {
			messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}
		MessageProvider provider = mock(MessageProvider.class);
		when(provider.getString(anyString())).thenAnswer(call -> messages.getString(call.getArgument(0)));
		BartizanMessages.init(provider);
		Field moneySymbol = BartizanSettings.class.getDeclaredField("moneySymbol"); // every message asks for it
		moneySymbol.setAccessible(true);
		moneySymbol.set(null, "$");

		String both = killLine(gun("strong", "   Damage: 25\n   Armor_Piercing: 1\n"));
		assertTrue(both.endsWith("Kills with 1 body hit."), both);

		String armoured = killLine(gun("shotgun", "   Damage: 3\n   Pellets: 8\n   Armor_Piercing: 0\n"));
		assertTrue(armoured.contains("Kills with 1 body hit. Iron armour: 2 hits, "), armoured);
	}

	/** The last line of the info command. */
	private String killLine(GunWeapon gun) throws Exception {
		CommandSender     sender = mock(CommandSender.class);
		WeaponInfoCommand info   = mock(WeaponInfoCommand.class, CALLS_REAL_METHODS);
		Method stats = WeaponInfoCommand.class.getDeclaredMethod("sendStats", CommandSender.class, GunWeapon.class);
		stats.setAccessible(true);
		stats.invoke(info, sender, gun);

		ArgumentCaptor<String> lines = ArgumentCaptor.forClass(String.class);
		verify(sender, atLeastOnce()).sendMessage(lines.capture());
		return ChatColor.stripColor(lines.getValue().replace('&', ChatColor.COLOR_CHAR));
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
	void trackingRangeIsTheSmallestOfAllWorlds() {
		YamlConfiguration worlds = new YamlConfiguration();
		worlds.set("default.entity-tracking-range.players", 128);
		worlds.set("arena.entity-tracking-range.players", 48);
		worlds.set("nether.view-distance", 5);

		assertEquals(48, TrackingRange.seen(worlds));
		assertEquals(0, TrackingRange.seen(null));
	}

	@Test
	void chatShowsFiveProblems() {
		List<String> problems = List.of("1", "2", "3", "4", "5", "6", "7");

		assertEquals(List.of("1", "2", "3", "4", "5", "%count% more".replace("%count%", "2")),
		             ReloadCommand.chatLines(problems, "%count% more"));
		assertEquals(List.of("1"), ReloadCommand.chatLines(List.of("1"), "%count% more"));
	}

}
