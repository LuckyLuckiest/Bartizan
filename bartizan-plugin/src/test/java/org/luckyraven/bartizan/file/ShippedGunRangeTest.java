package org.luckyraven.bartizan.file;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Range of the shipped guns")
class ShippedGunRangeTest {

	@Test
	@DisplayName("BZ-CF-23: the rifle and the Steyr AUG reach 60 blocks, further than the pistol")
	void riflesReachFurtherThanThePistol() throws Exception {
		assertEquals(60, distance("rifle"));
		assertEquals(60, distance("steyr_aug"));
		assertTrue(distance("rifle") > distance("pistol"));
	}

	private static int distance(String gun) throws Exception {
		try (InputStream in = ShippedGunRangeTest.class.getResourceAsStream("/weapon/" + gun + ".yml")) {
			assertNotNull(in, gun);
			YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
					new InputStreamReader(in, StandardCharsets.UTF_8));
			return yaml.getInt("Shoot.Projectile.Distance");
		}
	}

}
