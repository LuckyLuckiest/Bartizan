package org.luckyraven.bartizan.attachment;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.bartizan.configuration.AmmunitionAddon;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.file.BartizanSettings;
import org.luckyraven.bartizan.support.MetaItems;
import org.luckyraven.bartizan.weapon.WeaponManager;
import org.luckyraven.bartizan.weapon.WeaponService;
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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The shipped guns and attachments in a folder of their own, with items that keep their data. */
public final class AttachmentFixture implements AutoCloseable {

	public final WeaponAddon     guns = new WeaponAddon(null);
	public final AttachmentAddon attachments;
	public final WeaponService   service;

	private final Path folder;

	public AttachmentFixture(Path folder, String... weapons) throws Exception {
		MetaItems.install();
		this.folder = folder;
		messages();

		JavaPlugin        plugin     = PluginMocks.plugin(folder);
		FileManager       files      = new FileManager(plugin);
		AmmunitionManager ammunition = new AmmunitionManager();
		files.addFile(new FileHandler(plugin, copy("items/ammunition.yml")), false);
		new AmmunitionAddon(files, ammunition, null).initialize();
		for (String name : weapons) {
			guns.registerWeapon(ammunition, new FileHandler(plugin, copy("weapon/" + name + ".yml")));
		}

		attachments = new AttachmentAddon(folder, guns);
		attachments.onInitialize(true);
		service = new WeaponManager(guns, attachments);
	}

	private void messages() throws Exception {
		YamlConfiguration text = new YamlConfiguration();
		try (InputStream in = getClass().getClassLoader().getResourceAsStream("message/message_en.yml")) {
			text.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}
		var provider = mock(org.luckyraven.keystone.message.MessageProvider.class);
		when(provider.getString(anyString())).thenAnswer(call -> text.getString(call.getArgument(0)));
		BartizanMessages.init(provider);
		Field moneySymbol = BartizanSettings.class.getDeclaredField("moneySymbol"); // every message asks for it
		moneySymbol.setAccessible(true);
		moneySymbol.set(null, "$");
	}

	private File copy(String resource) throws IOException {
		Path file = folder.resolve(resource);
		Files.createDirectories(file.getParent());
		try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
			Files.copy(in, file);
		}
		return file.toFile();
	}

	/** A gun as a player gets it. */
	public ItemStack gun(String name) {
		return service.createTransientWeapon(name).buildItem();
	}

	public ItemStack loose(String name) {
		return attachments.get(name).orElseThrow().buildItem();
	}

	/** Puts attachments on without the checks of a click, and lets the gun read its item. */
	public ItemStack with(ItemStack gun, String... names) {
		for (String name : names) {
			AttachmentTag.put(gun, attachments.get(name).orElseThrow().place(), loose(name));
		}
		service.syncItem(gun, null);
		return gun;
	}

	/** The live gun of this item, as every shot asks for it. */
	public GunWeapon live(ItemStack gun) {
		return (GunWeapon) service.validateAndGetWeapon(null, gun);
	}

	public void write(String file, String text) throws IOException {
		Files.writeString(folder.resolve("attachment").resolve(file), text);
	}

	@Override
	public void close() {
		MetaItems.uninstall();
	}

}
