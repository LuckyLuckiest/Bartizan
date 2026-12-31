package org.luckyraven.bartizan.configuration;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The numbers the owner approved on 30 December 2026 (BZ-CF-24): with these every special weapon can do its job. */
@DisplayName("shipped weapons - special weapons")
class ShippedSpecialWeaponsTest {

	private static YamlConfiguration weapon(String name) {
		return YamlConfiguration.loadConfiguration(new InputStreamReader(
				Objects.requireNonNull(ShippedSpecialWeaponsTest.class.getResourceAsStream("/weapon/" + name + ".yml")),
				StandardCharsets.UTF_8));
	}

	@Test
	@DisplayName("the tomahawk hits instead of exploding, the molotov breaks at the first touch, the grenade kills")
	void throwables() {
		YamlConfiguration tomahawk = weapon("tomahawk");
		assertEquals(0, tomahawk.getDouble("Throw.Explosion_Radius"));
		assertEquals(14, tomahawk.getInt("Throw.Explosion_Damage"));
		assertTrue(tomahawk.getInt("Throw.Fuse_Time") >= 60);

		YamlConfiguration molotov = weapon("molotov");
		assertEquals(List.of("block", "entity"), molotov.getStringList("Throw.Explosion.Detonation.Impact_When"));
		assertTrue(molotov.getInt("Throw.Fuse_Time") >= 100);

		YamlConfiguration grenade = weapon("grenade");
		double            within2 = grenade.getInt("Throw.Explosion_Damage") *
		                            (1 - 2 / grenade.getDouble("Throw.Explosion_Radius"));
		assertEquals("sphere", grenade.getString("Throw.Explosion.Shape"));
		assertEquals(20, within2, 0.01);
	}

	@Test
	@DisplayName("the rocket kills within 3.6 blocks, throws people away and breaks blocks that come back")
	void rocket() {
		YamlConfiguration rocket = weapon("rocket_launcher");
		String            blast  = "Shoot.Projectile.Explosion.";
		assertEquals(100, rocket.getInt("Stats.Damage"));
		assertEquals(1, rocket.getInt("Stats.Magazine"), "one rocket, then a long reload");
		assertEquals(20, rocket.getInt(blast + "Damage") * (1 - 3.6 / rocket.getDouble(blast + "Radius")), 0.01);
		assertTrue(rocket.getDouble(blast + "Knockback") >= 2);
		assertTrue(rocket.getBoolean(blast + "Block_Damage"));
		assertEquals(3, rocket.getDouble(blast + "Block_Radius"));
		assertEquals(600, rocket.getInt(blast + "Block_Restore_Ticks"));
		assertTrue(rocket.getList("Effects.On_Explode") == null, "the explosion is heard 192 blocks away, see sounds.yml");
	}

	@Test
	@DisplayName("one ray gun magazine kills, and the flamethrower does about five damage a second")
	void rayGunAndFlamethrower() {
		YamlConfiguration rayGun = weapon("ray_gun");
		assertTrue(rayGun.getInt("Ammunition.Capacity") * rayGun.getDouble("Shoot.Beam.Damage.Base") >= 20);

		YamlConfiguration flamer  = weapon("flamethrower");
		double            aSecond = 20.0 / flamer.getInt("Shoot.Rate") * flamer.getDouble("Modifiers.Flat_Damage");
		assertEquals(4, aSecond, 0.01, "and the fire itself adds about one");
	}

}
