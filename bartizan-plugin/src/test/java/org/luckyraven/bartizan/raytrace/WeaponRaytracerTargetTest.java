package org.luckyraven.bartizan.raytrace;

import org.apache.logging.log4j.Level;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.event.WeaponRayTargetHitEvent;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.luckyraven.bartizan.api.raytrace.RayTarget;
import org.luckyraven.bartizan.api.raytrace.RayTargetProvider;
import org.luckyraven.bartizan.api.raytrace.RaytraceContext;
import org.luckyraven.bartizan.api.raytrace.RaytraceRequest;
import org.luckyraven.bartizan.api.raytrace.WeaponVisualSpawner;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.ProjectileState;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.DamageData;
import org.luckyraven.bartizan.api.weapon.dto.DropoffStep;
import org.luckyraven.bartizan.api.weapon.dto.ModifiersData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.api.weapon.modifiers.DamageMath;
import org.luckyraven.bartizan.api.weapon.modifiers.action.FlatDamageModifier;
import org.luckyraven.bartizan.api.weapon.modifiers.action.PenetrationModifier;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.support.LogCapture;
import org.luckyraven.bartizan.wearable.WearableService;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Task 15 (0.6.3): {@code advanceRay} asks every {@link RayTargetProvider} on the ServicesManager for something to hit
 * and lets the nearest of entity, provider target and block win (ties: entity, then target, then block). A target hit
 * fires {@link WeaponRayTargetHitEvent} and ends the ray.
 * <p>
 * The world is a mock: the block and entity scans return fixed hits on the +X axis, and each provider places its
 * target at an absolute X, answering with the distance from the step's origin.
 */
@DisplayName("WeaponRaytracerImpl — ray targets from other plugins")
class WeaponRaytracerTargetTest {

	private final World       world  = mock(World.class);
	private final Weapon      weapon = mock(Weapon.class);
	private final List<Event> events = new ArrayList<>();

	private Consumer<Event> listener = event -> { };

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		// An uncancelled block hit spawns a cosmetic block-crack particle through XParticle.
		BukkitRegistryFixture.install();
	}

	private static RayTargetProvider targetAt(double x, Object handle) {
		return (request, origin, direction, max) -> new RayTarget(handle, x - origin.getX());
	}

	private WeaponRaytracerImpl raytracer() {
		return new WeaponRaytracerImpl(mock(WearableService.class), mock(BlockDamageManager.class),
		                               mock(WeaponVisualSpawner.class), mock(EffectRunner.class));
	}

	private RaytraceRequest request(double gravity) {
		return request(gravity, 64);
	}

	private RaytraceRequest request(double gravity, double maxDistance) {
		return RaytraceRequest.builder()
		                      .shooter(mock(LivingEntity.class))
		                      .weapon(weapon)
		                      .origin(new Location(world, 0, 0, 0))
		                      .direction(new Vector(1, 0, 0))
		                      .maxDistance(maxDistance)
		                      .gravity(gravity)
		                      .build();
	}

	private RaytraceContext context() {
		return new RaytraceContext(request(0), new ProjectileState(weapon, 10.0));
	}

	private void modifiers(ModifiersData data) {
		when(weapon.getModifiersData()).thenReturn(data);
	}

	private Entity entityAt(double x) {
		Entity entity = mock(Entity.class);
		when(entity.getLocation()).thenReturn(new Location(world, x, 0, 0));
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(),
		                            any(Predicate.class)))
				.thenReturn(new RayTraceResult(new Vector(x, 0, 0), entity));
		return entity;
	}

	private Block blockAt(double x) {
		Block block = mock(Block.class);
		when(world.rayTraceBlocks(any(Location.class), any(Vector.class), anyDouble(), any(FluidCollisionMode.class),
		                          anyBoolean()))
				.thenReturn(new RayTraceResult(new Vector(x, 0, 0), block, BlockFace.WEST));
		return block;
	}

	/** Runs {@code shot} with Bukkit mocked, the given providers registered and every fired event recorded. */
	private void withProviders(Runnable shot, RayTargetProvider... providers) {
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			PluginManager pluginManager = mock(PluginManager.class);
			bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
			doAnswer(invocation -> {
				Event event = invocation.getArgument(0);
				events.add(event);
				listener.accept(event);
				return null;
			}).when(pluginManager).callEvent(any());

			ServicesManager services = mock(ServicesManager.class);
			bukkit.when(Bukkit::getServer).thenReturn(mock(Server.class));
			bukkit.when(Bukkit::getServicesManager).thenReturn(services);
			Plugin owner = mock(Plugin.class);
			List<RegisteredServiceProvider<RayTargetProvider>> registrations = Arrays.stream(providers)
			                                                                         .map(p -> new RegisteredServiceProvider<>(
					                                                                         RayTargetProvider.class, p,
					                                                                         ServicePriority.Normal, owner))
			                                                                         .toList();
			when(services.getRegistrations(RayTargetProvider.class)).thenReturn(registrations);

			shot.run();
		}
	}

	private List<WeaponRayTargetHitEvent> targetEvents() {
		return events.stream()
		             .filter(WeaponRayTargetHitEvent.class::isInstance)
		             .map(WeaponRayTargetHitEvent.class::cast)
		             .toList();
	}

	private List<WeaponRaytraceImpactEvent> impactEvents() {
		return events.stream()
		             .filter(WeaponRaytraceImpactEvent.class::isInstance)
		             .map(WeaponRaytraceImpactEvent.class::cast)
		             .toList();
	}

	@Test
	@DisplayName("no providers: the entity is hit exactly as before")
	void noProviders_unchanged() {
		modifiers(new ModifiersData());
		Entity          entity = entityAt(10);
		RaytraceContext ctx    = context();

		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)));

		assertEquals(1, events.size());
		assertSame(entity, impactEvents().get(0).getHitEntity());
		assertTrue(ctx.isTerminalHit());
		assertEquals(0, ctx.getRemaining());
	}

	@Test
	@DisplayName("entity at 10, target at 6: the target event at 6, no entity impact, the ray ends")
	void targetNearerThanEntity_wins() {
		modifiers(new ModifiersData());
		entityAt(10);
		Object          handle = new Object();
		RaytraceContext ctx    = context();

		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, handle));

		assertEquals(1, events.size());
		WeaponRayTargetHitEvent event = targetEvents().get(0);
		assertSame(handle, event.getTarget().handle());
		assertEquals(6.0, event.getImpactPoint().getX(), 1e-9);
		assertTrue(ctx.isTerminalHit());
		assertEquals(0, ctx.getRemaining());
		assertEquals(6.0, ctx.getTracerSegments().get(ctx.getTracerSegments().size() - 1).getX(), 1e-9);
	}

	@Test
	@DisplayName("entity at 6, target at 10: the entity is hit, no target event")
	void targetBehindEntity_loses() {
		modifiers(new ModifiersData());
		Entity entity = entityAt(6);

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(10, "t"));

		assertTrue(targetEvents().isEmpty());
		assertSame(entity, impactEvents().get(0).getHitEntity());
	}

	@Test
	@DisplayName("block at 6, target at 10: block impact only")
	void targetBehindBlock_loses() {
		modifiers(new ModifiersData());
		Block block = blockAt(6);

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(10, "t"));

		assertTrue(targetEvents().isEmpty());
		assertEquals(1, impactEvents().size());
		assertSame(block, impactEvents().get(0).getHitBlock());
	}

	@Test
	@DisplayName("all at 6: the entity; target and block at 6: the target")
	void tie_entityThenTargetThenBlock() {
		modifiers(new ModifiersData());
		Entity entity = entityAt(6);
		blockAt(6);

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		assertTrue(targetEvents().isEmpty());
		assertEquals(1, impactEvents().size());
		assertSame(entity, impactEvents().get(0).getHitEntity());

		events.clear();
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(),
		                            any(Predicate.class))).thenReturn(null);

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		assertEquals(1, events.size());
		assertEquals(1, targetEvents().size());
	}

	@Test
	@DisplayName("a target beyond the scan distance is ignored; NaN and -1 throw in the constructor")
	void beyondTheStep_ignored() {
		modifiers(new ModifiersData());
		RaytraceContext ctx = context();

		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, 0, 0, 0),
		                                               new Location(world, 5, 0, 0)), targetAt(6, "t"));

		assertTrue(events.isEmpty());
		assertTrue(!ctx.isTerminalHit());

		assertThrows(IllegalArgumentException.class, () -> new RayTarget("t", Double.NaN));
		assertThrows(IllegalArgumentException.class, () -> new RayTarget("t", -1));
		assertThrows(IllegalArgumentException.class, () -> new RayTarget("t", Double.POSITIVE_INFINITY));
	}

	@Test
	@DisplayName("targets at 8 and 5: the event carries the one at 5")
	void twoProviders_nearestWins() {
		modifiers(new ModifiersData());

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)),
		              targetAt(8, "far"), targetAt(5, "near"));

		assertEquals(1, targetEvents().size());
		assertEquals("near", targetEvents().get(0).getTarget().handle());
		assertEquals(5.0, targetEvents().get(0).getTarget().distance(), 1e-9);
	}

	@Test
	@DisplayName("a throwing provider is skipped: the entity behind is still hit, two shots log one warning")
	void providerThrows_theShotGoesOn() {
		modifiers(new ModifiersData());
		Entity              entity    = entityAt(10);
		WeaponRaytracerImpl raytracer = raytracer();
		RayTargetProvider broken = (request, origin, direction, max) -> {
			throw new IllegalStateException("boom");
		};

		try (LogCapture capture = LogCapture.attach(WeaponRaytracerImpl.class)) {
			withProviders(() -> {
				raytracer.advanceSegment(context(), new Location(world, 0, 0, 0), new Location(world, 20, 0, 0));
				raytracer.advanceSegment(context(), new Location(world, 0, 0, 0), new Location(world, 20, 0, 0));
			}, broken);

			assertEquals(1, capture.count(Level.WARN, "Ray target provider"));
		}

		assertEquals(2, impactEvents().size());
		assertSame(entity, impactEvents().get(1).getHitEntity());
		assertTrue(targetEvents().isEmpty());
	}

	@Test
	@DisplayName("a weapon with entity penetration still ends on the target")
	void penetratingBullet_stopsAtTarget() {
		ModifiersData data = new ModifiersData();
		data.setPenetration(new PenetrationModifier(0, 3, 0.0));
		modifiers(data);
		entityAt(10);
		RaytraceContext ctx = context();

		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		assertEquals(1, events.size());
		assertEquals(1, targetEvents().size());
		assertEquals(0, ctx.getState().getEntitiesPenetrated());
		assertTrue(ctx.isTerminalHit());
	}

	@Test
	@DisplayName("a stepped projectile's segment hits the target through advanceSegment")
	void steppedProjectile_hitsTarget() {
		modifiers(new ModifiersData());
		RaytraceContext ctx = context();

		withProviders(() -> {
			WeaponRaytracerImpl raytracer = raytracer();
			raytracer.advanceSegment(ctx, new Location(world, 0, 0, 0), new Location(world, 3, 0, 0));
			raytracer.advanceSegment(ctx, new Location(world, 3, 0, 0), new Location(world, 6, 0, 0));
			raytracer.advanceSegment(ctx, new Location(world, 6, 0, 0), new Location(world, 9, 0, 0));
		}, targetAt(7, "t"));

		assertEquals(1, targetEvents().size());
		assertEquals(7.0, targetEvents().get(0).getImpactPoint().getX(), 1e-9);
		assertTrue(ctx.isTerminalHit());
	}

	@Test
	@DisplayName("a weapon that is not a gun: the event's damage equals what a non-living entity takes there")
	void damage_matchesNonLivingEntity() {
		ModifiersData data = new ModifiersData();
		data.setFlatDamage(new FlatDamageModifier(2.5));
		modifiers(data);

		entityAt(6);
		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)));
		double entityDamage = impactEvents().get(0).getDamage();

		events.clear();
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(),
		                            any(Predicate.class))).thenReturn(null);
		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		assertEquals(12.5, entityDamage, 1e-9);
		assertEquals(entityDamage, targetEvents().get(0).getDamage(), 1e-9);
	}

	@Test
	@DisplayName("a cancelling listener: the ray still ends, nothing else changes")
	void cancelled_bulletStillStops() {
		modifiers(new ModifiersData());
		entityAt(10);
		listener = event -> {
			if (event instanceof WeaponRayTargetHitEvent hit) {
				hit.setCancelled(true);
			}
		};
		RaytraceContext ctx = context();

		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		assertEquals(1, events.size());
		assertTrue(targetEvents().get(0).isCancelled());
		assertTrue(ctx.isTerminalHit());
		assertEquals(0, ctx.getRemaining());
	}

	@Test
	@DisplayName("a gravity shot ends on the target, in range or on the drop arc, instead of flying on past it")
	void gravityShot_endsOnTarget() {
		modifiers(new ModifiersData());

		for (double maxDistance : new double[] {64, 4}) {
			events.clear();
			double[]          furthestAsked = {0};
			RayTargetProvider provider      = (request, origin, direction, max) -> {
				furthestAsked[0] = Math.max(furthestAsked[0], origin.getX());
				return new RayTarget("t", Math.max(0, 6 - origin.getX()));
			};

			withProviders(() -> raytracer().fireInstant(request(0.5, maxDistance)), provider);

			assertEquals(1, events.size(), "max " + maxDistance);
			assertEquals(1, targetEvents().size(), "max " + maxDistance);
			assertTrue(furthestAsked[0] <= 6, "the ray went on past the target from x=" + furthestAsked[0]);
		}
	}

	@Test
	@DisplayName("no providers: a gravity shot on a non-living entity arcs on from the impact as on 0.6.2")
	void noProviders_gravityShotOnNonLivingEntity_unchanged() {
		modifiers(new ModifiersData());
		Entity entity = entityAt(10);
		// Its centre stays ahead of every arc origin, so the behind-the-origin filter keeps it: the mocked scan then
		// re-detects it from its own impact point, as a long minecart or boat can be.
		when(entity.getLocation()).thenReturn(new Location(world, 1000, 0, 0));

		withProviders(() -> raytracer().fireInstant(request(0.5)));

		assertTrue(impactEvents().size() > 1, "the arc did not run: " + impactEvents().size() + " impact events");
		impactEvents().forEach(event -> assertSame(entity, event.getHitEntity()));
	}

	@Test
	@DisplayName("the impact point is a copy")
	void impactPoint_isACopy() {
		modifiers(new ModifiersData());

		withProviders(() -> raytracer().advanceSegment(context(), new Location(world, 0, 0, 0),
		                                               new Location(world, 20, 0, 0)), targetAt(6, "t"));

		WeaponRayTargetHitEvent event = targetEvents().get(0);
		event.getImpactPoint().setX(99);
		assertEquals(6.0, event.getImpactPoint().getX(), 1e-9);
	}

	// ------------------------------------------------------------------
	// Distance drop (0.6.3 owner ruling: a ray target takes the gun's drop, like a living target)
	// ------------------------------------------------------------------

	private static final List<DropoffStep> DROP = List.of(new DropoffStep(10, -3));

	private GunWeapon gun(List<DropoffStep> drop, double flat) {
		GunWeapon     gun    = mock(GunWeapon.class);
		DamageData    damage = new DamageData();
		ModifiersData mods   = new ModifiersData();
		damage.setDropoff(drop);
		if (flat != 0) mods.setFlatDamage(new FlatDamageModifier(flat));
		when(gun.getDamageData()).thenReturn(damage);
		when(gun.getModifiersData()).thenReturn(mods);
		return gun;
	}

	/** The damage the target event reports for a shot from x=0 whose current step starts at {@code from}. */
	private double targetDamage(Weapon shotWeapon, double baseDamage, double from, double targetX) {
		events.clear();
		RaytraceRequest request = RaytraceRequest.builder()
		                                         .shooter(mock(LivingEntity.class))
		                                         .weapon(shotWeapon)
		                                         .origin(new Location(world, 0, 0, 0))
		                                         .direction(new Vector(1, 0, 0))
		                                         .maxDistance(64)
		                                         .gravity(0)
		                                         .build();
		RaytraceContext ctx = new RaytraceContext(request, new ProjectileState(shotWeapon, baseDamage));
		withProviders(() -> raytracer().advanceSegment(ctx, new Location(world, from, 0, 0),
		                                               new Location(world, from + 30, 0, 0)), targetAt(targetX, "t"));
		return targetEvents().get(0).getDamage();
	}

	@Test
	@DisplayName("a gun with a drop: the far target hit reports less, by exactly the drop a living target gets")
	void gunDrop_farHitReportsLess() {
		GunWeapon gun = gun(DROP, 0);

		double near = targetDamage(gun, 10.0, 0, 5);
		double far  = targetDamage(gun, 10.0, 0, 15);

		assertEquals(10.0, near, 1e-9);
		assertEquals(10.0 + DamageMath.dropoff(DROP, 15), far, 1e-9);
		assertEquals(7.0, far, 1e-9);
	}

	@Test
	@DisplayName("the drop is measured from the shot's origin, not from the current step, as for a living target")
	void gunDrop_measuredFromShotOrigin() {
		// Step starts at x=10, target at x=15: 5 blocks into the step, 15 from the muzzle.
		assertEquals(7.0, targetDamage(gun(DROP, 0), 10.0, 10, 15), 1e-9);
	}

	@Test
	@DisplayName("a gun with a drop: the drop comes before the flat damage")
	void gunDrop_thenFlatDamage() {
		assertEquals(9.5, targetDamage(gun(DROP, 2.5), 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a gun without a drop reports the same near and far")
	void gunWithoutDrop_sameNearAndFar() {
		GunWeapon gun = gun(List.of(), 0);

		assertEquals(10.0, targetDamage(gun, 10.0, 0, 5), 1e-9);
		assertEquals(10.0, targetDamage(gun, 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a weapon that is not a gun has no drop")
	void nonGun_noDrop() {
		modifiers(new ModifiersData());

		assertEquals(10.0, targetDamage(weapon, 10.0, 0, 5), 1e-9);
		assertEquals(10.0, targetDamage(weapon, 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a drop larger than the damage floors the reported damage at zero")
	void gunDrop_flooredAtZero() {
		assertEquals(0.0, targetDamage(gun(List.of(new DropoffStep(10, -50)), 0), 10.0, 0, 15), 1e-9);
	}

	// ------------------------------------------------------------------
	// Non-living entities take the same damage as a ray target (0.6.3 owner ruling: one damage for a hit)
	// ------------------------------------------------------------------

	/** The damage the impact event reports for {@code hit} at {@code hitX}, shot from x=0, step starting at {@code from}. */
	private double impactDamage(WeaponRaytracerImpl tracer, Weapon shotWeapon, double baseDamage, double from,
	                            Entity hit, double hitX) {
		events.clear();
		when(hit.getLocation()).thenReturn(new Location(world, hitX, 0, 0));
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(),
		                            any(Predicate.class))).thenReturn(new RayTraceResult(new Vector(hitX, 0, 0), hit));
		RaytraceRequest request = RaytraceRequest.builder()
		                                         .shooter(mock(LivingEntity.class))
		                                         .weapon(shotWeapon)
		                                         .origin(new Location(world, 0, 0, 0))
		                                         .direction(new Vector(1, 0, 0))
		                                         .maxDistance(64)
		                                         .gravity(0)
		                                         .build();
		RaytraceContext ctx = new RaytraceContext(request, new ProjectileState(shotWeapon, baseDamage));
		withProviders(() -> tracer.advanceSegment(ctx, new Location(world, from, 0, 0),
		                                          new Location(world, from + 30, 0, 0)));
		return impactEvents().get(0).getDamage();
	}

	private double entityDamage(Weapon shotWeapon, double baseDamage, double from, double entityX) {
		return impactDamage(raytracer(), shotWeapon, baseDamage, from, mock(Entity.class), entityX);
	}

	@Test
	@DisplayName("a gun with a drop: a far non-living entity takes less, by exactly the drop a living target gets")
	void nonLiving_gunDrop_farHitTakesLess() {
		GunWeapon gun = gun(DROP, 0);

		double near = entityDamage(gun, 10.0, 0, 5);
		double far  = entityDamage(gun, 10.0, 0, 15);

		assertEquals(10.0, near, 1e-9);
		assertEquals(10.0 + DamageMath.dropoff(DROP, 15), far, 1e-9);
		assertEquals(7.0, far, 1e-9);
	}

	@Test
	@DisplayName("a non-living entity: the drop is measured from the shot's origin, then the flat damage")
	void nonLiving_gunDrop_fromOriginThenFlat() {
		assertEquals(7.0, entityDamage(gun(DROP, 0), 10.0, 10, 15), 1e-9);
		assertEquals(9.5, entityDamage(gun(DROP, 2.5), 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a non-living entity: a gun without a drop and a weapon that is not a gun are the same near and far")
	void nonLiving_noDrop_unchanged() {
		assertEquals(10.0, entityDamage(gun(List.of(), 0), 10.0, 0, 5), 1e-9);
		assertEquals(10.0, entityDamage(gun(List.of(), 0), 10.0, 0, 15), 1e-9);

		modifiers(new ModifiersData());
		assertEquals(10.0, entityDamage(weapon, 10.0, 0, 5), 1e-9);
		assertEquals(10.0, entityDamage(weapon, 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a non-living entity: a drop larger than the damage floors it at zero")
	void nonLiving_gunDrop_flooredAtZero() {
		assertEquals(0.0, entityDamage(gun(List.of(new DropoffStep(10, -50)), 0), 10.0, 0, 15), 1e-9);
	}

	@Test
	@DisplayName("a non-living entity and a ray target at the same spot take the same damage")
	void nonLiving_equalsRayTarget() {
		GunWeapon gun = gun(DROP, 2.5);

		double entity = entityDamage(gun, 10.0, 0, 15);
		when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(),
		                            any(Predicate.class))).thenReturn(null);

		assertEquals(targetDamage(gun, 10.0, 0, 15), entity, 1e-9);
	}

	@Test
	@DisplayName("a living target's damage is unchanged: base 10, drop -3 at 15 blocks, no armour, gives 7")
	void living_gunDrop_unchanged() {
		WearableService wearables = mock(WearableService.class);
		when(wearables.applyWearableReduction(anyDouble(), any(), anyBoolean()))
				.thenAnswer(invocation -> invocation.getArgument(0));
		WeaponRaytracerImpl tracer = new WeaponRaytracerImpl(wearables, mock(BlockDamageManager.class),
		                                                     mock(WeaponVisualSpawner.class), mock(EffectRunner.class));

		// Hit at mid-body height, so no hit-zone bonus applies.
		LivingEntity living = mock(LivingEntity.class);
		when(living.getBoundingBox()).thenReturn(new BoundingBox(14.7, -1.0, -0.3, 15.3, 0.8, 0.3));

		assertEquals(7.0, impactDamage(tracer, gun(DROP, 0), 10.0, 0, living, 15), 1e-9);
	}

}
