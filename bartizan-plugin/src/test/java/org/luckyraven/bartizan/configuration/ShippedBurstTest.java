package org.luckyraven.bartizan.configuration;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("shipped weapons - burst mode")
class ShippedBurstTest {

	@Test
	@DisplayName("BZ-WM-20: the rifle and the MP5 fire three rounds in burst, a tick apart")
	void rifleAndMp5_burstOfThree() {
		for (String name : new String[]{"rifle", "mp5"}) {
			YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
					Objects.requireNonNull(getClass().getResourceAsStream("/weapon/" + name + ".yml")),
					StandardCharsets.UTF_8));

			assertEquals(3, yaml.getInt("Shoot.Projectile.Per_Shot"), name);
			// the parser casts Cooldown to whole ticks, so anything under 1 fires the burst all at once
			assertEquals(1, (int) yaml.getDouble("Shoot.Projectile.Cooldown"), name);
		}
	}

}
