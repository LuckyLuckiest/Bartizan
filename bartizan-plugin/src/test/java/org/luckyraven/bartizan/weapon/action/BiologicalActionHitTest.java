package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.BiologicalWeapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.status.StatusEffectService;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BiologicalAction - the shot hurts first, then it makes sick")
class BiologicalActionHitTest {

	@Test
	@DisplayName("BZ-FA-01, BZ-FA-19: a landed shot does its damage and infects, a refused one does neither")
	void infect_onlyWhenItLanded() {
		World world = mock(World.class); // a Location holds its world weakly
		for (boolean lands : new boolean[]{true, false}) {
			BiologicalWeapon    weapon  = WeaponFixtures.biologicalWeapon(3);
			StatusEffectService status  = mock(StatusEffectService.class);
			Player              shooter = mock(Player.class), target = mock(Player.class);
			Location            spot    = new Location(world, 0, 64, 0);
			when(shooter.getEyeLocation()).thenReturn(spot);
			when(target.isValid()).thenReturn(true);
			when(target.getHealth()).thenReturn(20.0, lands ? 12.0 : 20.0);
			WeaponRaytraceImpactEvent impact = mock(WeaponRaytraceImpactEvent.class);
			when(impact.getHitEntity()).thenReturn(target);
			when(impact.getImpactPoint()).thenReturn(spot);

			try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
			     MockedStatic<WearableService> wearables = mockStatic(WearableService.class)) {
				PluginManager plugins = mock(PluginManager.class);
				bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);

				new BiologicalAction(weapon, mock(WeaponRaytracer.class), mock(EffectRunner.class), status,
				                     mock(WeaponService.class)).infect(impact, shooter, 8, 2);

				verify(target).damage(8, shooter);
				assertEquals(world, spot.getWorld());
				if (lands) {
					verify(status).apply(target, shooter, weapon, 2);
					ArgumentCaptor<WeaponEntityDamageEvent> event = ArgumentCaptor.captor();
					verify(plugins).callEvent(event.capture());
					assertEquals(8, event.getValue().getDamage());
				} else {
					verify(status, never()).apply(any(), any(), any(), anyInt());
					verify(plugins, never()).callEvent(any());
				}
			}
		}
	}

}
