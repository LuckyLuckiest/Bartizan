package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.RaytraceRequest;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.luckyraven.bartizan.api.weapon.MeleeWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.ModifiersData;
import org.luckyraven.bartizan.api.weapon.modifiers.action.ArmorPiercingModifier;
import org.luckyraven.bartizan.api.weapon.modifiers.ModifierHandler;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.mockito.MockedStatic;

import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@DisplayName("MeleeAction - what a landed and a refused swing do to the victim")
class MeleeActionHitTest {

	private final World  world  = mock(World.class);
	private final Player player = mockPlayer();

	@Test
	@DisplayName("BZ-FA-20: a refused hit does not push the victim")
	void refusedHit_noPush() {
		Target target = new Target(0, 2);

		swing(new ModifiersData(), target.entity);

		verify(target.entity, never()).setVelocity(any());
	}

	@Test
	@DisplayName("BZ-RT-34: god mode stops a melee hit before the game is asked")
	void godMode_noHit() {
		Target target = new Target(0, 2, Player.class);
		when(target.entity.isInvulnerable()).thenReturn(true);

		swing(new ModifiersData(), target.entity);

		verify(target.entity, never()).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("BZ-FA-33: the hit protection is cleared before the hit, and put back when the hit was refused")
	void hitProtection_clearedThenRestoredWhenRefused() {
		Target target = new Target(0, 2);

		swing(new ModifiersData(), target.entity);

		assertEquals(0, target.ticksAtDamage.get());
		assertEquals(15, target.noDamageTicks.get());
	}

	@Test
	@DisplayName("BZ-FA-33: after a hit the next click on the same person is heard at once")
	void landedHit_nextClickIsHeard() {
		Target target = new Target(0, 2);
		when(target.entity.getMaximumNoDamageTicks()).thenReturn(20);
		doAnswer(i -> {
			target.noDamageTicks.set(20); // as the game does
			when(target.entity.getHealth()).thenReturn(14.0);
			return null;
		}).when(target.entity).damage(anyDouble(), any());

		swing(new ModifiersData(), target.entity);

		assertEquals(10, target.noDamageTicks.get());
	}

	@Test
	@DisplayName("BZ-FA-20: armour piercing is one hit, with one number, by the attacker")
	void armorPiercing_oneSourcedHit() {
		Target        target    = new Target(0, 2);
		ModifiersData modifiers = new ModifiersData();
		modifiers.setArmorPiercing(new ArmorPiercingModifier(0.1));

		try (MockedStatic<ModifierHandler> handler = mockStatic(ModifierHandler.class)) {
			handler.when(() -> ModifierHandler.calculateArmorPiercingDamage(anyDouble(), any(), any(Weapon.class)))
			       .thenReturn(9.25);

			swing(modifiers, target.entity);
		}

		verify(target.entity).damage(9.25, player);
		verify(target.entity, never()).damage(anyDouble());
	}

	@Test
	@DisplayName("BZ-FA-34: two people side by side are both hit")
	void sideBySide_bothHit() {
		Target left  = new Target(-0.4, 2);
		Target right = new Target(0.4, 2);

		swing(new ModifiersData(), left.entity, right.entity);

		verify(left.entity).damage(anyDouble(), any());
		verify(right.entity).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("BZ-FA-34: a person behind another one is not hit")
	void behind_notHit() {
		Target front = new Target(0, 1.5);
		Target back  = new Target(0, 2.3);

		swing(new ModifiersData(), front.entity, back.entity);

		verify(front.entity).damage(anyDouble(), any());
		verify(back.entity, never()).damage(anyDouble(), any());
	}

	/** Every ray "hits" the first candidate its own entity filter lets through. */
	private void swing(ModifiersData modifiers, LivingEntity... candidates) {
		MeleeWeapon weapon = WeaponFixtures.meleeWeapon(5);
		weapon.setModifiersData(modifiers);

		WeaponRaytracer raytracer = mock(WeaponRaytracer.class);
		doAnswer(invocation -> {
			RaytraceRequest request = invocation.getArgument(0);
			for (LivingEntity candidate : candidates) {
				if (!request.getEntityFilter().test(candidate)) continue;

				WeaponRaytraceImpactEvent event = mock(WeaponRaytraceImpactEvent.class);
				when(event.getHitEntity()).thenReturn(candidate);
				when(event.getShooter()).thenReturn(player);
				when(event.getImpactPoint()).thenReturn(new Location(world, 0, 65, 2));
				request.getImpactHandler().accept(event);
				break;
			}
			return null;
		}).when(raytracer).fireInstant(any());

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
			bukkit.when(Bukkit::getServicesManager).thenReturn(mock(ServicesManager.class));

			new MeleeAction(weapon, raytracer, new HashMap<>(), mock(EffectRunner.class), mock(WeaponService.class))
					.activate(player);
		}
	}

	private Player mockPlayer() {
		Player mock = mock(Player.class);
		when(mock.getEyeLocation()).thenReturn(new Location(world, 0, 65.6, 0, 0f, 0f));
		when(mock.getLocation()).thenReturn(new Location(world, 0, 64, 0, 0f, 0f));
		return mock;
	}

	/** A victim that refuses every hit (health never drops), with 15 ticks of hit protection left. */
	private final class Target {

		private final LivingEntity  entity;
		private final AtomicInteger noDamageTicks = new AtomicInteger(15);
		private final AtomicInteger ticksAtDamage = new AtomicInteger(-1);

		private Target(double x, double z) {
			this(x, z, LivingEntity.class);
		}

		private Target(double x, double z, Class<? extends LivingEntity> kind) {
			entity = mock(kind);
			when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
			when(entity.getLocation()).thenReturn(new Location(world, x, 64, z));
			when(entity.getHealth()).thenReturn(20.0);
			when(entity.isValid()).thenReturn(true);
			when(entity.getVelocity()).thenReturn(new Vector());
			when(entity.getNoDamageTicks()).thenAnswer(i -> noDamageTicks.get());
			doAnswer(i -> {
				noDamageTicks.set(i.getArgument(0));
				return null;
			}).when(entity).setNoDamageTicks(anyInt());
			doAnswer(i -> {
				ticksAtDamage.set(noDamageTicks.get());
				return null;
			}).when(entity).damage(anyDouble(), any());
		}

	}

}
