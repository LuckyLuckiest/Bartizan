package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.RaytraceRequest;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.ModifiersData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.api.weapon.modifiers.action.PenetrationModifier;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.support.ShootingRange;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BZ-RT-30: the body box is scanned enlarged, so past a hit the next scan found the same person again: near the edge of
 * the body they were wounded twice, through the middle the second find was thrown away together with everybody behind.
 */
@DisplayName("WeaponRaytracerImpl - one ray wounds each person in line once")
class WeaponRaytracerPenetrationTest {

	private final ShootingRange range = new ShootingRange();

	private Vector direction = new Vector(1, 0, 0);

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private static WeaponRaytracerImpl raytracer() {
		WearableService wearables = mock(WearableService.class);
		when(wearables.applyWearableReduction(anyDouble(), any(), anyBoolean()))
				.thenAnswer(invocation -> invocation.getArgument(0));
		return new WeaponRaytracerImpl(wearables, mock(BlockDamageManager.class), mock(WeaponVisualSpawner.class),
		                               mock(EffectRunner.class));
	}

	private static ModifiersData penetration(int blocks, int entities, double reduction) {
		ModifiersData modifiers = new ModifiersData();
		modifiers.setPenetration(new PenetrationModifier(blocks, entities, reduction));
		return modifiers;
	}

	/** One shot of base damage 10 along {@link #direction}, starting {@code z} beside the middle of the people on the range. */
	private void shoot(ModifiersData modifiers, double z, double maxDistance, double gravity) {
		Weapon weapon = mock(Weapon.class);
		when(weapon.getModifiersData()).thenReturn(modifiers);
		when(weapon.getName()).thenReturn("test");

		RaytraceRequest request = RaytraceRequest.builder()
		                                         .shooter(range.shooter())
		                                         .weapon(weapon)
		                                         .origin(new Location(range.world(), 0, 1, z))
		                                         .direction(direction)
		                                         .maxDistance(maxDistance)
		                                         .baseDamage(10)
		                                         .gravity(gravity)
		                                         .projectileSpeed(8)
		                                         .build();
		withBukkit(() -> raytracer().fireInstant(request));
	}

	private static void withBukkit(Runnable shot) {
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
			shot.run();
		}
	}

	private static double lost(LivingEntity person) {
		return 100.0 - person.getHealth();
	}

	@Test
	@DisplayName("a shot beside the body, inside the enlarged box, wounds once")
	void edgeOfTheBody_woundsOnce() {
		LivingEntity person = range.person(LivingEntity.class, 10, 0);
		// passes the body at z=0.4 on its way outwards
		direction = new Vector(1, 0, 0.01);

		shoot(penetration(2, 3, 0.25), 0.3, 60, 0);

		verify(person, times(1)).damage(anyDouble(), any());
		assertEquals(10.0, lost(person), 1e-9);
	}

	@Test
	@DisplayName("a rifle shot (2-3-0.25) through the middle: three people in line, the fourth stays unhurt")
	void middle_reachesThirdPersonWithTheLossOfTheFile() {
		LivingEntity first  = range.person(LivingEntity.class, 10, 0);
		LivingEntity second = range.person(LivingEntity.class, 12, 0);
		LivingEntity third  = range.person(LivingEntity.class, 14, 0);
		LivingEntity fourth = range.person(LivingEntity.class, 16, 0);

		shoot(penetration(2, 3, 0.25), 0, 60, 0);

		assertEquals(10.0, lost(first), 1e-9);
		assertEquals(7.5, lost(second), 1e-9);
		assertEquals(5.625, lost(third), 1e-9);
		verify(fourth, never()).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("a beam without a limit: five people in line, each next one 15 percent less")
	void beam_fivePeople() {
		LivingEntity[] people = new LivingEntity[5];
		for (int i = 0; i < people.length; i++) {
			people[i] = range.person(LivingEntity.class, 5 + 2 * i, 0);
		}

		shoot(penetration(0, Integer.MAX_VALUE, 0.15), 0.35, 60, 0);

		for (int i = 0; i < people.length; i++) {
			verify(people[i], times(1)).damage(anyDouble(), any());
			assertEquals(10.0 * Math.pow(0.85, i), lost(people[i]), 1e-9, "person " + (i + 1));
		}
	}

	@Test
	@DisplayName("people pressed together are wounded one after the other, nobody is skipped")
	void crowd_nobodySkipped() {
		LivingEntity first  = range.person(LivingEntity.class, 10, 0);
		LivingEntity second = range.person(LivingEntity.class, 10.2, 0);
		LivingEntity third  = range.person(LivingEntity.class, 12, 0);

		shoot(penetration(2, 3, 0.25), 0, 60, 0);

		assertEquals(10.0, lost(first), 1e-9);
		assertEquals(7.5, lost(second), 1e-9);
		assertEquals(5.625, lost(third), 1e-9);
	}

	@Test
	@DisplayName("somebody touching the shooter's back does not swallow the shot")
	void personBehindTheShooter_doesNotSwallowTheShot() {
		LivingEntity behind = range.person(LivingEntity.class, -0.5, 0);
		LivingEntity ahead  = range.person(LivingEntity.class, 10, 0);

		shoot(new ModifiersData(), 0, 60, 0);

		assertEquals(0.0, lost(behind), 1e-9);
		assertEquals(10.0, lost(ahead), 1e-9);
	}

	@Test
	@DisplayName("without penetration the shot stops at the first person, on the drop arc too")
	void noPenetration_stopsAtTheFirst() {
		LivingEntity first  = range.person(LivingEntity.class, 10, 0);
		LivingEntity second = range.person(LivingEntity.class, 12, 0);

		for (double maxDistance : new double[] {60, 5}) {
			shoot(new ModifiersData(), 0, maxDistance, 0.1);
		}

		verify(first, times(2)).damage(anyDouble(), any());
		verify(second, never()).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("without penetration a hit that was refused stops the shot as well")
	void noPenetration_refusedHit_stopsTheShot() {
		Player first = range.person(Player.class, 10, 0);
		when(first.getHealth()).thenReturn(100.0);
		LivingEntity second = range.person(LivingEntity.class, 12, 0);

		shoot(new ModifiersData(), 0, 60, 0.1);

		verify(first, times(1)).damage(anyDouble(), any());
		verify(second, never()).damage(anyDouble(), any());
	}

	@Test
	@DisplayName("a penetrating shot reaches the next person beyond the range too, on the drop arc")
	void penetration_continuesOnTheDropArc() {
		LivingEntity inRange = range.person(LivingEntity.class, 8, 0);
		LivingEntity onArc   = range.person(LivingEntity.class, 12, 0);
		LivingEntity later   = range.person(LivingEntity.class, 17, 0);

		shoot(penetration(2, 3, 0.25), 0, 10, 0.05);

		assertEquals(10.0, lost(inRange), 1e-9);
		assertEquals(7.5, lost(onArc), 1e-9);
		assertEquals(5.625, lost(later), 1e-9);
	}

	@Test
	@DisplayName("an AWP shot (5-5-0.1) uses its whole budget: five panes and five people")
	void awp_fivePanesAndFivePeople() {
		LivingEntity[] people = new LivingEntity[5];
		for (int i = 0; i < people.length; i++) {
			range.wall(Material.GLASS, 4 + 4 * i, 5 + 4 * i);
			people[i] = range.person(LivingEntity.class, 6.5 + 4 * i, 0);
		}
		GunWeapon awp = WeaponFixtures.gunWeapon(5, 1);
		awp.setModifiersData(penetration(5, 5, 0.1));

		withBukkit(() -> WeaponShooting.fire(null, raytracer(), range.shooter(), awp, mock(EffectRunner.class)));

		for (int i = 0; i < people.length; i++) {
			verify(people[i], times(1)).damage(anyDouble(), any());
		}
	}

}
