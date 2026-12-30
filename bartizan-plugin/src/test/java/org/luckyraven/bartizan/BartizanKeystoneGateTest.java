package org.luckyraven.bartizan;

import org.bstats.bukkit.Metrics;
import org.bukkit.Server;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.bootstrap.BartizanContext;
import org.mockito.MockedConstruction;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase H23 (T-19, T-28): Bartizan 0.7.0 stores item tags through Keystone 2.0.0, so it refuses to enable on a
 * Keystone whose major version is below 2 (or unreadable, or absent), before touching anything Keystone 1.x lacks, and
 * still disables cleanly afterwards. NBTAPI is no longer a dependency.
 */
@DisplayName("Bartizan - Keystone 2 version gate (H23)")
class BartizanKeystoneGateTest {

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"1.17.1", "1.13.0", "abc", "", "v2.0.0"})
	@DisplayName("refuses Keystone 1.x, a missing Keystone and an unreadable version, and disables cleanly")
	void refusesOldOrUnreadableKeystone(String keystoneVersion) {
		Bartizan      bartizan      = mockBartizan();
		PluginManager pluginManager = bartizan.getServer().getPluginManager();
		stubKeystone(pluginManager, keystoneVersion);

		try (MockedConstruction<BartizanContext> contexts = mockConstruction(BartizanContext.class);
		     MockedConstruction<Metrics> ignored = mockConstruction(Metrics.class)) {
			bartizan.onEnable();

			assertTrue(contexts.constructed().isEmpty(), "nothing past the gate may run");
		}

		verify(pluginManager).disablePlugin(bartizan);
		assertDoesNotThrow(bartizan::onDisable);
	}

	@ParameterizedTest
	@ValueSource(strings = {"2.0.0", "2.0.0-SNAPSHOT", "2.1.3", "10.0.0"})
	@DisplayName("accepts Keystone 2.0.0 and newer")
	void acceptsKeystoneTwo(String keystoneVersion) {
		Bartizan      bartizan      = mockBartizan();
		PluginManager pluginManager = bartizan.getServer().getPluginManager();
		stubKeystone(pluginManager, keystoneVersion);

		try (MockedConstruction<BartizanContext> contexts = mockConstruction(BartizanContext.class);
		     MockedConstruction<Metrics> ignored = mockConstruction(Metrics.class)) {
			bartizan.onEnable();

			assertEquals(1, contexts.constructed().size());
		}

		verify(pluginManager, never()).disablePlugin(bartizan);
	}

	@Test
	@DisplayName("the refusal is one line naming both versions, or 'none' when Keystone is absent")
	void refusalLine() {
		Plugin keystone = mock(Plugin.class);
		when(keystone.getDescription()).thenReturn(
				new PluginDescriptionFile("Keystone", "1.17.1", "org.luckyraven.keystone.KeystonePlugin"));

		assertEquals("Bartizan 0.7.0 needs Keystone 2.0.0 or newer, found 1.17.1. It stays disabled.",
		             Bartizan.keystoneVersionRefusal("0.7.0", keystone));
		assertEquals("Bartizan 0.7.0 needs Keystone 2.0.0 or newer, found none. It stays disabled.",
		             Bartizan.keystoneVersionRefusal("0.7.0", null));
	}

	@Test
	@DisplayName("plugin.yml no longer depends on NBTAPI, only on Keystone")
	void descriptorDropsNbtApi() throws Exception {
		try (InputStream in = Bartizan.class.getClassLoader().getResourceAsStream("plugin.yml")) {
			assertNotNull(in);
			YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
					new InputStreamReader(in, StandardCharsets.UTF_8));

			assertEquals(List.of("Keystone"), yaml.getStringList("depend"));
			assertFalse(yaml.getStringList("softdepend").contains("NBTAPI"));
		}
	}

	@Test
	@DisplayName("no source or pom names NBTAPI's de.tr7zw packages")
	void noNbtApiReferences() throws Exception {
		Path root = Path.of(System.getProperty("user.dir")).getParent();
		try (Stream<Path> files = Files.walk(root)) {
			List<Path> hits = files.filter(p -> !p.toString().contains("target"))
			                       // hidden folders hold no source of ours, e.g. a local copy of an old Gangland
			                       .filter(p -> !root.relativize(p).toString().startsWith("."))
			                       .filter(p -> p.toString().endsWith(".java") || p.toString().endsWith("pom.xml"))
			                       .filter(p -> !p.getFileName().toString().equals("BartizanKeystoneGateTest.java"))
			                       .filter(p -> {
				                       try {
					                       return Files.readString(p).contains("de.tr7zw");
				                       } catch (Exception e) {
					                       return false;
				                       }
			                       })
			                       .toList();
			assertTrue(hits.isEmpty(), "files naming de.tr7zw: " + hits);
		}
	}

	private static Bartizan mockBartizan() {
		Bartizan bartizan = mock(Bartizan.class);
		doCallRealMethod().when(bartizan).onEnable();
		doCallRealMethod().when(bartizan).onDisable();

		Server          server          = mock(Server.class);
		PluginManager   pluginManager   = mock(PluginManager.class);
		ServicesManager servicesManager = mock(ServicesManager.class);
		when(server.getPluginManager()).thenReturn(pluginManager);
		when(server.getServicesManager()).thenReturn(servicesManager);
		when(bartizan.getServer()).thenReturn(server);
		when(bartizan.getDescription()).thenReturn(
				new PluginDescriptionFile("Bartizan", "0.7.0", "org.luckyraven.bartizan.Bartizan"));
		return bartizan;
	}

	private static void stubKeystone(PluginManager pluginManager, String version) {
		if (version == null) return; // no Keystone plugin loaded
		Plugin keystone = mock(Plugin.class);
		when(keystone.getDescription()).thenReturn(
				new PluginDescriptionFile("Keystone", version, "org.luckyraven.keystone.KeystonePlugin"));
		when(pluginManager.getPlugin("Keystone")).thenReturn(keystone);
	}

}
