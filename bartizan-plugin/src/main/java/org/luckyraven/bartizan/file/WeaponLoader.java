package org.luckyraven.bartizan.file;

import lombok.CustomLog;
import lombok.Getter;
import org.bukkit.configuration.InvalidConfigurationException;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.keystone.persistence.FileManager;
import org.luckyraven.keystone.persistence.FolderLoader;
import org.luckyraven.keystone.persistence.config.ConfigIssue;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.configuration.parser.SoundFile;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

@CustomLog
public class WeaponLoader extends FolderLoader {

	private final Bartizan          bartizan;
	private final FileManager       fileManager;
	private final WeaponAddon       weaponAddon;
	private final AmmunitionManager ammunitionManager;
	// what /bartizan reload shows the player who typed it
	@Getter
	private final List<String>      problems = new ArrayList<>();

	public WeaponLoader(Bartizan bartizan,
	                    FileManager fileManager,
	                    WeaponAddon weaponAddon,
	                    AmmunitionManager ammunitionManager) {
		super(bartizan, "weapon", fileManager);
		this.bartizan          = bartizan;
		this.fileManager       = fileManager;
		this.weaponAddon       = weaponAddon;
		this.ammunitionManager = ammunitionManager;
	}

	/**
	 * Base names of every {@code weapon/*.yml} bundled at {@code codeSource} (the plugin jar, or a classes directory
	 * under tests), so the expected-file list can never drift from what the jar actually ships.
	 */
	public static List<String> bundledWeaponNames(@Nullable URL codeSource) {
		if (codeSource == null) return List.of();

		List<String> names = new ArrayList<>();
		try {
			File source = new File(codeSource.toURI());
			if (source.isDirectory()) {
				File[] files = new File(source, "weapon").listFiles((dir, name) -> name.endsWith(".yml"));
				if (files != null) for (File file : files) names.add(file.getName());
			} else {
				try (JarFile jar = new JarFile(source)) {
					jar.stream()
					   .map(ZipEntry::getName)
					   .filter(name -> name.startsWith("weapon/") && name.endsWith(".yml") && name.indexOf('/', 7) < 0)
					   .map(name -> name.substring(7))
					   .forEach(names::add);
				}
			}
		} catch (IOException | URISyntaxException | IllegalArgumentException exception) {
			log.warn("Could not list the bundled weapon defaults in {}: {}", codeSource, exception.getMessage());
		}
		Collections.sort(names);
		return names.stream().map(name -> name.substring(0, name.length() - 4)).toList();
	}

	@Override
	public void initialize() {
		DeliveredFiles files = new DeliveredFiles(bartizan.getDataFolder().toPath(), WeaponLoader::shipped);
		files.deliver("weapon", shippedFiles());
		files.deliver("", List.of(SoundFile.NAME));

		problems.clear();
		ConfigReport sounds = new ConfigReport();
		SoundFile.load(bartizan.getDataFolder().toPath().resolve(SoundFile.NAME), sounds);
		sounds.issues().forEach(issue -> problems.add(WeaponAddon.chatLine(issue)));
		if (!sounds.isEmpty()) sounds.log(log);
		this.load(true, fileHandler -> {
			// a file with a writing mistake reads as empty; say the mistake, not what seems to be missing
			ConfigReport parsed = fileHandler.getParseReport();
			if (parsed != null && parsed.hasErrors()) {
				parsed.issues().forEach(issue -> problems.add(WeaponAddon.chatLine(issue)));
				log.error("There was a problem loading the weapon: {}", parsed.issues().get(0).render());
				return;
			}

			try {
				weaponAddon.registerWeapon(ammunitionManager, fileHandler)
				           .issues()
				           .forEach(issue -> problems.add(WeaponAddon.chatLine(issue)));
			} catch (RuntimeException exception) {
				problems.add(fileHandler.getName() + ".yml could not be loaded: " + exception.getMessage());
				throw exception;
			} catch (InvalidConfigurationException exception) {
				problems.add(exception.getMessage());
				log.error("There was a problem loading the weapon: {}", exception.getMessage());
			}
		}, fileManager);
	}

	/** Every weapon file in our jar, so the list can never drift from what we ship. */
	private static List<String> shippedFiles() {
		CodeSource source = WeaponLoader.class.getProtectionDomain().getCodeSource();
		return bundledWeaponNames(source == null ? null : source.getLocation()).stream()
		                                                                       .map(name -> name + ".yml")
		                                                                       .toList();
	}

	@Nullable
	private static String shipped(String name) {
		try (InputStream in = WeaponLoader.class.getResourceAsStream("/" + name)) {
			return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			return null;
		}
	}

	/**
	 * Wipes the previously-loaded weapon catalogue before {@link #onInitialize} re-parses the {@code weapon/}
	 * folder on {@code /bartizan reload} (BeanLifecycle.onClear, gate {@code BZ-CF-12}). Without this, a weapon
	 * file that stops parsing on reload leaves its old, pre-edit {@link WeaponAddon} entry in place forever - {@code
	 * clear()} also drops {@code folderFiles} so a deleted custom weapon file isn't re-registered from its stale
	 * in-memory {@link org.luckyraven.keystone.persistence.FileHandler}.
	 */
	@Override
	public void onClear() {
		clear();
		weaponAddon.clear();
	}

}
