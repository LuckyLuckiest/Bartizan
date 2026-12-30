package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.luckyraven.bartizan.api.raytrace.RaytraceRequest;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.support.ShootingRange;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * BZ-RT-25: every bullet set the victim's fire ticks to the weapon's own value, 0 for a normal gun, and so put out a
 * burning person.
 */
@DisplayName("WeaponRaytracerImpl - a gun hit and the fire of the victim")
class WeaponRaytracerFireTicksTest {

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	@ParameterizedTest(name = "weapon {0}, burning {1} -> {2}")
	@CsvSource({"0, 157, 157", "0, -20, -20", "40, 157, 157", "100, -20, 100"})
	void fireAfterTheHit(int weaponTicks, int burning, int expected) {
		ShootingRange range  = new ShootingRange();
		LivingEntity  victim = range.person(LivingEntity.class, 10, 0);
		victim.setFireTicks(burning);
		GunWeapon gun = WeaponFixtures.gunWeapon(30, 1);
		gun.getDamageData().setFireTicks(weaponTicks);

		WearableService wearables = mock(WearableService.class);
		when(wearables.applyWearableReduction(anyDouble(), any(), anyBoolean()))
				.thenAnswer(invocation -> invocation.getArgument(0));
		when(wearables.reduceFireTicks(anyInt(), any())).thenAnswer(invocation -> invocation.getArgument(0));
		WeaponRaytracerImpl raytracer = new WeaponRaytracerImpl(wearables, mock(BlockDamageManager.class),
		                                                        mock(WeaponVisualSpawner.class),
		                                                        mock(EffectRunner.class));

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
			raytracer.fireInstant(RaytraceRequest.builder()
			                                     .shooter(range.shooter())
			                                     .weapon(gun)
			                                     .origin(new Location(range.world(), 0, 1, 0))
			                                     .direction(new Vector(1, 0, 0))
			                                     .baseDamage(5)
			                                     .build());
		}

		assertEquals(95.0, victim.getHealth(), 1e-9);
		assertEquals(expected, victim.getFireTicks());
	}

}
