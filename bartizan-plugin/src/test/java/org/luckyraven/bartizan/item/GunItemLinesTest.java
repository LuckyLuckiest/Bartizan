package org.luckyraven.bartizan.item;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.StatChange;
import org.luckyraven.bartizan.configuration.AmmunitionAddon;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.file.BartizanSettings;
import org.luckyraven.bartizan.support.PerStackNbtAccessor;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.item.nbt.NbtBridge;
import org.luckyraven.keystone.message.MessageProvider;
import org.luckyraven.keystone.persistence.FileHandler;
import org.luckyraven.keystone.persistence.FileManager;
import org.luckyraven.keystone.testkit.PluginMocks;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The bars on the guns we ship, written by the same call that every shot and every reload makes. */
@DisplayName("the bars on the gun item")
class GunItemLinesTest {

	@TempDir
	Path tempDir;

	private final YamlConfiguration messages = new YamlConfiguration();
	private final ItemStack         item     = mock(ItemStack.class);
	private final ItemMeta          meta     = mock(ItemMeta.class);

	private List<String> lore = new ArrayList<>();

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	@BeforeEach
	void setUp() throws Exception {
		NbtBridge.install(new PerStackNbtAccessor());

		try (InputStream in = getClass().getClassLoader().getResourceAsStream("message/message_en.yml")) {
			messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}
		MessageProvider provider = mock(MessageProvider.class);
		when(provider.getString(anyString())).thenAnswer(call -> messages.getString(call.getArgument(0)));
		BartizanMessages.init(provider);
		Field moneySymbol = BartizanSettings.class.getDeclaredField("moneySymbol"); // every message asks for it
		moneySymbol.setAccessible(true);
		moneySymbol.set(null, "$");

		// an item that keeps its lore and its data, as on a server
		Map<NamespacedKey, Object> kept = new HashMap<>();
		PersistentDataContainer    data = mock(PersistentDataContainer.class);
		when(data.get(any(), any())).thenAnswer(call -> kept.get(call.<NamespacedKey>getArgument(0)));
		doAnswer(call -> kept.put(call.getArgument(0), call.getArgument(2)))
				.when(data).set(any(), any(), any());
		doAnswer(call -> kept.remove(call.<NamespacedKey>getArgument(0))).when(data).remove(any());
		when(item.getType()).thenReturn(Material.IRON_HOE);
		when(item.getItemMeta()).thenReturn(meta);
		when(meta.getPersistentDataContainer()).thenReturn(data);
		when(meta.hasLore()).thenAnswer(call -> !lore.isEmpty());
		when(meta.getLore()).thenAnswer(call -> new ArrayList<>(lore));
		doAnswer(call -> lore = new ArrayList<>(call.<List<String>>getArgument(0)))
				.when(meta).setLore(any());
	}

	@AfterEach
	void tearDown() {
		NbtBridge.reset();
	}

	@Test
	@DisplayName("a gun a player already carries gets the lines of the design at its first use")
	void rifle() throws Exception {
		GunWeapon rifle = shipped("rifle");
		lore.add("own lore");

		use(rifle);

		assertEquals(List.of("own lore", "",
		                     "&a||||||||&8||||||||||||  &7Damage &f3 &8(7 hits)",
		                     "&a||||||||||||&8||||||||  &7Fire rate &f700",
		                     "&a||||||||||&8||||||||||  &7Range &f60 &8(full damage to 20)",
		                     "&a|||||||||||||||&8|||||  &7Accuracy &f77 &8(aimed)",
		                     "&a||||||||||||&8||||||||  &7Control &f59",
		                     "&a|||||||||||||||||&8|||  &7Mobility &f85",
		                     "&7Magazine &f45&7, reload &f4 s"),
		             lore.stream().map(line -> line.replace(ChatColor.COLOR_CHAR, '&')).toList());
	}

	@Test
	@DisplayName("pellets, bursts, one hit, a gun that cannot aim, a reload round by round")
	void otherGuns() throws Exception {
		use(shipped("shotgun"));
		assertEquals("||||||||||||||||||||  Damage 3 x 8 (1 hit)", line("Damage"));
		assertEquals("Magazine 8, reload 0.6 s a round", line("Magazine"));

		use(shipped("steyr_aug"));
		assertEquals("||||||||||||||||||||  Fire rate 700, bursts of 3", line("Fire rate"));
		assertEquals(7, green("Fire rate"), "35: the pause between two bursts counts");

		GunWeapon flareGun = shipped("flare_gun");
		use(flareGun);
		assertEquals(0, flareGun.getStats().get(GunStat.ZOOM));
		assertEquals("||||||||||||||||||||  Accuracy " +
		             Math.round(100 / (1 + flareGun.getSpreadData().getStanding())), line("Accuracy"));
	}

	@Test
	@DisplayName("a bar has at least one mark and never more than 20")
	void marks() throws Exception {
		use(shipped("rocket_launcher"));

		assertEquals(20, green("Damage"));
		assertEquals(1, green("Control"));
		assertEquals("||||||||||||||||||||  Control 0", line("Control"));
	}

	@Test
	@DisplayName("a shot leaves the lore alone")
	void shotDoesNotWrite() throws Exception {
		GunWeapon rifle = shipped("rifle");
		use(rifle);
		rifle.consumeShot();
		use(rifle);

		verify(meta, times(1)).setLore(any());
	}

	@Test
	@DisplayName("a changed number changes its bar, and the lines of other plugins stay where they are")
	void changedNumber() throws Exception {
		GunWeapon rifle = shipped("rifle");
		lore.add("own lore");
		use(rifle);
		lore.add("Soulbound");
		int lines = lore.size();

		rifle.setStats(rifle.getStats().with(List.of(new StatChange(GunStat.RANGE, StatChange.Op.SET, 120))));
		rifle.setCurrentSelectiveFire(SelectiveFire.BURST);
		use(rifle);

		assertEquals(lines, lore.size());
		assertEquals("own lore", lore.get(0));
		assertEquals("Soulbound", lore.get(lines - 1));
		assertEquals(20, green("Range"));
		assertTrue(line("Fire rate").endsWith("bursts of 3"));
	}

	@Test
	@DisplayName("a line set to nothing is not shown")
	void emptyLine() throws Exception {
		GunWeapon rifle = shipped("rifle");
		use(rifle);
		int lines = lore.size();

		messages.set("Gun_Item.Mobility", "");
		use(rifle);

		assertEquals(lines - 1, lore.size());
		assertTrue(lore.stream().noneMatch(line -> line.contains("Mobility")));
	}

	@Test
	@DisplayName("a lore given with the item string stands above the bars, not instead of them")
	void loreOfAnItemString() throws Exception {
		GunWeapon rifle = spy(shipped("rifle"));
		use(rifle);
		int lines = lore.size();
		doReturn(item).when(rifle).buildItem();
		WeaponService service = mock(WeaponService.class);
		when(service.createTransientWeapon("rifle")).thenReturn(rifle);

		new WeaponConverter(service).convert("weapon", "rifle", Map.of("lore", "A gift"));

		assertEquals("A gift", lore.get(0));
		assertEquals(lines + 1, lore.size());
	}

	@Test
	@DisplayName("a weapon that is no gun has no bars")
	void knife() throws Exception {
		weapon("knife").updateWeaponData(new ItemBuilder(item));

		verify(meta, never()).setLore(any());
	}

	@Test
	@DisplayName("a changed fill or colour is written, though the plain text is the same")
	void colourOnlyChange() throws Exception {
		messages.set("Gun_Item.Range", "%bar%  &7Range");
		GunWeapon rifle = shipped("rifle");
		use(rifle);
		int lines = lore.size();

		rifle.setStats(rifle.getStats().with(List.of(new StatChange(GunStat.RANGE, StatChange.Op.SET, 120))));
		use(rifle);
		assertEquals(20, green("Range"));

		messages.set("Gun_Item.Magazine", "&eMagazine %magazine%, reload %reload% s");
		use(rifle);
		assertTrue(lore.get(lore.size() - 1).startsWith(ChatColor.YELLOW.toString()));
		assertEquals(lines, lore.size());
	}

	@Test
	@DisplayName("bars another plugin took away come back, and old bars it puts back go")
	void loreSetByAnotherPlugin() throws Exception {
		GunWeapon rifle = shipped("rifle");
		use(rifle);
		List<String> first = lore;

		lore = new ArrayList<>(List.of("enchant"));
		use(rifle);
		assertEquals(first.size() + 1, lore.size());

		rifle.setStats(rifle.getStats().with(List.of(new StatChange(GunStat.RANGE, StatChange.Op.SET, 120))));
		use(rifle);
		List<String> current = lore;
		lore = new ArrayList<>(first.subList(1, 7));
		lore.add("Soulbound");
		use(rifle);

		assertEquals(current.size(), lore.size());
		assertEquals("Soulbound", lore.get(lore.size() - 1));
		assertEquals(20, green("Range"));
	}

	private void use(GunWeapon gun) {
		gun.updateWeaponData(new ItemBuilder(item));
	}

	private String line(String word) {
		return lore.stream().map(ChatColor::stripColor).filter(line -> line.contains(word)).findFirst().orElseThrow();
	}

	private long green(String word) {
		String line = lore.stream().filter(text -> text.contains(word)).findFirst().orElseThrow();
		return line.substring(0, line.indexOf(ChatColor.DARK_GRAY.toString())).chars().filter(c -> c == '|').count();
	}

	private GunWeapon shipped(String name) throws Exception {
		// a copy, as every gun of a player is one
		return (GunWeapon) weapon(name).clone();
	}

	private Weapon weapon(String name) throws Exception {
		JavaPlugin        plugin     = PluginMocks.plugin(tempDir);
		FileManager       files      = new FileManager(plugin);
		AmmunitionManager ammunition = new AmmunitionManager();
		files.addFile(new FileHandler(plugin, copy("items/ammunition.yml")), false);
		new AmmunitionAddon(files, ammunition, null).initialize();

		WeaponAddon addon = new WeaponAddon(null);
		addon.registerWeapon(ammunition, new FileHandler(plugin, copy("weapon/" + name + ".yml")));
		return addon.getWeapon(name);
	}

	private File copy(String resource) throws IOException {
		Path file = tempDir.resolve(resource);
		Files.createDirectories(file.getParent());
		if (Files.exists(file)) return file.toFile();

		try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
			Files.copy(in, file);
		}
		return file.toFile();
	}

}
