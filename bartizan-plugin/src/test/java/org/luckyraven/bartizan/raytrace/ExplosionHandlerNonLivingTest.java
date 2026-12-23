package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.ThrowableWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ThrowableData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.api.weapon.modifiers.ExplosionMath;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.support.InteractionFixture;
import org.luckyraven.bartizan.weapon.action.ThrowableAction;
import org.luckyraven.keystone.util.ParticleUtil;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 0.6.3 owner ruling: a blast reaches non-living entities (a minecart car) as a bullet does, with the shape,
 * line-of-sight and falloff a living victim gets, and fires one {@link DamageKind#EXPLOSION}
 * {@link WeaponEntityDamageEvent} each. Bartizan's own visuals and kinds a bullet should not stop on get nothing.
 */
@DisplayName("ExplosionHandler.explode - non-living entities in the blast")
class ExplosionHandlerNonLivingTest {

	private final World               world        = mock(World.class);
	private final WeaponVisualSpawner visuals      = mock(WeaponVisualSpawner.class);
	private final Player              shooter      = mock(Player.class);
	private final Weapon              weapon       = mock(Weapon.class);
	private final Location            centre       = new Location(world, 0, 64, 0);
	private final List<Event>         events       = new ArrayList<>();

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private ExplosionHandler handler() {
		WeaponRaytracer raytracer = mock(WeaponRaytracer.class);
		when(raytracer.getVisualSpawner()).thenReturn(visuals);
		when(weapon.getName()).thenReturn("test_rocket");
		return new ExplosionHandler(mock(JavaPlugin.class), raytracer, mock(BlockDamageManager.class),
		                            mock(EffectRunner.class));
	}

	private static ExplosionData data(ExplosionData.Exposure exposure) {
		ExplosionData data = new ExplosionData();
		data.setRadius(5);
		data.setDamage(50);
		data.setExposure(exposure);
		return data;
	}

	private <T extends Entity> T entity(Class<T> type, double x) {
		T entity = mock(type);
		when(entity.getLocation()).thenReturn(new Location(world, x, 64, 0));
		when(entity.getBoundingBox()).thenReturn(new BoundingBox(x - 0.5, 64, -0.5, x + 0.5, 64.7, 0.5));
		when(entity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
		when(entity.isValid()).thenReturn(true);
		return entity;
	}

	private void explode(ExplosionData data, Entity... nearby) {
		when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
				.thenReturn(List.of(nearby));
		try (MockedStatic<ParticleUtil> particles = mockStatic(ParticleUtil.class);
		     MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
			doAnswer(invocation -> events.add(invocation.getArgument(0))).when(pluginManager).callEvent(any());

			handler().explode(weapon, data, centre, shooter, 0);
		}
	}

	private List<WeaponEntityDamageEvent> damageEvents() {
		return events.stream()
		             .filter(WeaponEntityDamageEvent.class::isInstance)
		             .map(WeaponEntityDamageEvent.class::cast)
		             .toList();
	}

	private void cover() {
		when(world.rayTraceBlocks(any(Location.class), any(Vector.class), anyDouble(), any(FluidCollisionMode.class),
		                          anyBoolean()))
				.thenReturn(new RayTraceResult(new Vector(1, 64, 0), mock(Block.class), BlockFace.WEST));
	}

	@Test
	@DisplayName("a minecart 2 blocks out: one EXPLOSION event with the falloff a living victim there gets")
	void minecartInRange_oneExplosionEvent() {
		Minecart cart = entity(Minecart.class, 2);

		explode(data(ExplosionData.Exposure.DISTANCE), cart);

		List<WeaponEntityDamageEvent> hits = damageEvents();
		assertEquals(1, hits.size());
		assertSame(cart, hits.get(0).getEntity());
		assertSame(shooter, hits.get(0).getShooter());
		assertEquals(DamageKind.EXPLOSION, hits.get(0).kind());
		assertEquals("test_rocket", hits.get(0).weaponName());
		assertEquals(ExplosionMath.damageAt(ExplosionData.Shape.SPHERE, 5, 50, new Vector(2, 0, 0)),
		             hits.get(0).getDamage(), 1e-9);
		assertEquals(30.0, hits.get(0).getDamage(), 1e-9);
	}

	@Test
	@DisplayName("a minecart outside the radius gets nothing")
	void minecartOutOfRange_nothing() {
		explode(data(ExplosionData.Exposure.DISTANCE), entity(Minecart.class, 6));

		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("Line_Of_Sight: a minecart behind cover gets nothing, one in the open gets the event")
	void lineOfSight_coverBlocks() {
		explode(data(ExplosionData.Exposure.LINE_OF_SIGHT), entity(Minecart.class, 2));
		assertEquals(1, damageEvents().size());

		events.clear();
		cover();
		explode(data(ExplosionData.Exposure.LINE_OF_SIGHT), entity(Minecart.class, 2));
		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("Line_Of_Sight is checked to the middle of the entity's box, not its feet")
	void lineOfSight_aimsAtMiddle() {
		explode(data(ExplosionData.Exposure.LINE_OF_SIGHT), entity(Minecart.class, 2));

		// From the centre (0, 64, 0) to the middle (2, 64.35, 0) of the cart's box.
		ArgumentCaptor<Vector> direction = ArgumentCaptor.forClass(Vector.class);
		ArgumentCaptor<Double> distance  = ArgumentCaptor.forClass(Double.class);
		verify(world).rayTraceBlocks(eq(centre), direction.capture(), distance.capture(),
		                             eq(FluidCollisionMode.NEVER), eq(true));
		Vector aimed = direction.getValue().multiply(distance.getValue());
		assertEquals(2.0, aimed.getX(), 1e-9);
		assertEquals(0.35, aimed.getY(), 1e-9);
		assertEquals(0.0, aimed.getZ(), 1e-9);
	}

	@Test
	@DisplayName("an entity already removed this tick (dead or no longer valid) gets nothing")
	void removedEntity_nothing() {
		Minecart invalid = entity(Minecart.class, 2);
		when(invalid.isValid()).thenReturn(false);
		Minecart dead = entity(Minecart.class, 2);
		when(dead.isDead()).thenReturn(true);

		explode(data(ExplosionData.Exposure.DISTANCE), invalid, dead);

		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("Bartizan's own visual and a cosmetic-tagged entity get nothing")
	void cosmetic_nothing() {
		Minecart visual = entity(Minecart.class, 2);
		when(visual.getEntityId()).thenReturn(77);
		when(visuals.isCosmetic(77)).thenReturn(true);

		Minecart tagged = entity(Minecart.class, 2);
		PersistentDataContainer pdc = mock(PersistentDataContainer.class);
		when(pdc.has(any(), eq(PersistentDataType.BYTE))).thenReturn(true);
		when(tagged.getPersistentDataContainer()).thenReturn(pdc);

		explode(data(ExplosionData.Exposure.DISTANCE), visual, tagged);

		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("a dropped item, an arrow, an experience orb and an item frame get nothing")
	void ineligibleKinds_nothing() {
		explode(data(ExplosionData.Exposure.DISTANCE), entity(Item.class, 2), entity(Arrow.class, 2),
		        entity(ExperienceOrb.class, 2), entity(ItemFrame.class, 2));

		assertTrue(damageEvents().isEmpty());
	}

	@Test
	@DisplayName("a living victim's blast damage is unchanged: 50 at 2 of 5 blocks is 30, then one event")
	void livingVictim_unchanged() {
		Zombie zombie = entity(Zombie.class, 2);
		when(zombie.isValid()).thenReturn(true);
		when(zombie.getHealth()).thenReturn(20.0, 10.0);

		explode(data(ExplosionData.Exposure.DISTANCE), zombie);

		verify(zombie).damage(30.0, shooter);
		assertEquals(1, damageEvents().size());
		assertEquals(30.0, damageEvents().get(0).getDamage(), 1e-9);
	}

	@Test
	@DisplayName("a grenade fires no event of its own before the blast: a car is hit once, by the blast")
	void grenade_noSecondEvent() throws Exception {
		ThrowableData throwable = new ThrowableData();
		throwable.setFuseTime(60);
		throwable.setExplosionRadius(5.0);
		throwable.setExplosionDamage(50);
		ThrowableWeapon grenade = new ThrowableWeapon(UUID.randomUUID(), "test_grenade", "&fTest Grenade",
		                                              WeaponType.THROWABLE, Material.IRON_HOE, 0, (short) 1, List.of(),
		                                              false, null, throwable, null, null);
		grenade.getExplosionData().setRadius(5);
		grenade.getExplosionData().setDamage(50);
		ThrowableAction action = new ThrowableAction(mock(JavaPlugin.class), grenade, mock(PluginFireRegistry.class),
		                                             mock(EffectRunner.class), mock(WeaponService.class));
		Minecart cart = entity(Minecart.class, 2);
		when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
				.thenReturn(List.of(cart));

		ExplosionHandler blast = mock(ExplosionHandler.class);
		Field instance = ExplosionHandler.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object previous = instance.get(null);
		instance.set(null, blast);

		Method detonate = ThrowableAction.class.getDeclaredMethod("detonate", Location.class, ThrowableData.class,
		                                                          Player.class, World.class);
		detonate.setAccessible(true);
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

			detonate.invoke(action, centre, throwable, shooter, world);

			verify(pluginManager, never()).callEvent(any(WeaponEntityDamageEvent.class));
			verify(blast).explode(eq(grenade), any(ExplosionData.class), eq(centre), eq(shooter), anyInt());
		} finally {
			instance.set(null, previous);
		}
	}

	@Test
	@DisplayName("an Interaction entity (a car's click box) gets nothing, the minecart beside it still does")
	void interactionEntity_nothing() {
		Minecart cart = entity(Minecart.class, 2);

		explode(data(ExplosionData.Exposure.DISTANCE), InteractionFixture.asInteraction(entity(Entity.class, 2)), cart);

		assertEquals(1, damageEvents().size());
		assertSame(cart, damageEvents().get(0).getEntity());
	}

}
