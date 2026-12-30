package org.luckyraven.bartizan.weapon.action;

import java.util.HashSet;
import org.mockito.MockedStatic;
import org.luckyraven.bartizan.wearable.WearableService;
import org.luckyraven.bartizan.api.weapon.dto.IncendiaryData;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.IncendiaryWeapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockStatic;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * BZ-FA-11: {@code IncendiaryAction.pendingDamage} leaked the same way {@code MeleeAction}'s did — see
 * {@code MeleeActionPendingDamageTest}'s javadoc. Here the sourced spray-tick damage call still leaks against a
 * fully invulnerable/creative target, since {@code target.damage()} raises no event at all in that case either.
 */
@DisplayName("IncendiaryAction.dealPendingDamage — synchronous drain (BZ-FA-11)")
class IncendiaryActionPendingDamageTest {

	@Test
	@DisplayName("drains pendingDamage in a finally, even when target.damage() throws")
	void dealPendingDamage_drainsEvenWhenDamageThrows() throws Exception {
		IncendiaryWeapon weapon = WeaponFixtures.incendiaryWeapon(5, 1);
		IncendiaryAction action = new IncendiaryAction(mock(JavaPlugin.class), mock(WeaponService.class), weapon,
		                                               mock(WeaponRaytracer.class), mock(PluginFireRegistry.class),
		                                               mock(EffectRunner.class));

		LivingEntity target   = mock(LivingEntity.class);
		UUID          targetId = UUID.randomUUID();
		when(target.getUniqueId()).thenReturn(targetId);
		doThrow(new RuntimeException("boom")).when(target).damage(anyDouble(), any());

		Method dealPendingDamage = IncendiaryAction.class.getDeclaredMethod("dealPendingDamage", LivingEntity.class,
				double.class, Entity.class);
		dealPendingDamage.setAccessible(true);

		assertThrows(InvocationTargetException.class,
				() -> dealPendingDamage.invoke(action, target, 0.001, mock(Entity.class)));

		assertFalse(IncendiaryAction.pendingDamage.contains(targetId),
				"a real EntityDamageByEntityEvent never fires here (target.damage() threw before Bukkit could "
						+ "dispatch one) — only the finally block removes the UUID");
	}

	/** One spray on a victim with {@code before} health that has {@code after} left. */
	private static LivingEntity spray(double before, double after, boolean inWater) {
		return spray(mock(LivingEntity.class), before, after, inWater);
	}

	private static LivingEntity spray(LivingEntity target, double before, double after, boolean inWater) {
		IncendiaryAction action = new IncendiaryAction(mock(JavaPlugin.class), mock(WeaponService.class),
		                                               WeaponFixtures.incendiaryWeapon(5, 1), mock(WeaponRaytracer.class),
		                                               mock(PluginFireRegistry.class), mock(EffectRunner.class));
		when(target.getUniqueId()).thenReturn(UUID.randomUUID());
		when(target.isValid()).thenReturn(true);
		when(target.getHealth()).thenReturn(before, after);
		when(target.isInWater()).thenReturn(inWater);
		WeaponRaytraceImpactEvent impact = mock(WeaponRaytraceImpactEvent.class);
		when(impact.getHitEntity()).thenReturn(target);

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
		     MockedStatic<WearableService> wearables = mockStatic(WearableService.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class)); // no Citizens there
			action.applyIncendiaryImpact(impact, new IncendiaryData(30.0, 5.0, 60, 2, 1), 0.4, new HashSet<>());
		}
		return target;
	}

	@Test
	@DisplayName("BZ-FA-18: a refused hit does not set anybody on fire, a landed one does")
	void refusedHit_noFire() {
		verify(spray(20, 20, false), never()).setFireTicks(anyInt());
		verify(spray(20, 19.6, false)).setFireTicks(anyInt());
	}

	@Test
	@DisplayName("BZ-RT-34: god mode keeps the flamethrower off, also when the shooter is in creative mode")
	void godMode_neitherHurtNorBurning() {
		Player god = mock(Player.class);
		when(god.isInvulnerable()).thenReturn(true);
		spray(god, 20, 19.6, false);

		verify(god, never()).damage(anyDouble(), any());
		verify(god, never()).setFireTicks(anyInt());
	}

	@Test
	@DisplayName("BZ-FA-26: water keeps the flame off")
	void inWater_noFlame() {
		LivingEntity wet = spray(20, 19.999, true);
		verify(wet, never()).setFireTicks(anyInt());
		verify(wet).damage(eq(0.001), any());
	}

	@Test
	@DisplayName("BZ-FA-26: keeping the trigger pressed hurts once a second, as fire does, not at every spray")
	void burn_keepsTheFireClock() {
		LivingEntity target = mock(LivingEntity.class);
		int[]        timer  = {0};
		int          hurt   = 0;
		when(target.getFireTicks()).thenAnswer(call -> timer[0]);
		doAnswer(call -> timer[0] = call.getArgument(0)).when(target).setFireTicks(anyInt());

		for (int tick = 0; tick < 200; tick++) {
			if (tick % 2 == 0) IncendiaryAction.burn(target, 60);
			assertTrue(timer[0] > 0, "burning all the time");
			if (timer[0] % 20 == 0) hurt++; // the vanilla rule
			timer[0]--;
		}
		assertTrue(hurt >= 9 && hurt <= 11, "hurt " + hurt + " times in 10 seconds");
	}

}
