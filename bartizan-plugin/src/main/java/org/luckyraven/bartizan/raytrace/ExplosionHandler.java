package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.PistonHead;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Airstrike;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Cluster;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Shape;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.api.weapon.modifiers.DamageMath;
import org.luckyraven.bartizan.api.weapon.modifiers.ExplosionMath;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.listener.projectile.CosmeticTag;
import org.luckyraven.bartizan.util.InteractionEntity;
import org.luckyraven.bartizan.weapon.DamageRules;
import org.luckyraven.keystone.util.ParticleUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.BiPredicate;

/**
 * Gate {@code HI-a} — the single AOE explosion path for both guns (rockets) and throwables (grenades), replacing
 * the old divergent {@code SteppedProjectileTask#fireExplosion} (linear falloff, no block damage, no
 * {@link WeaponEntityDamageEvent}) and {@code ThrowableAction#detonate}'s explosive branch (vanilla
 * {@code World#createExplosion} blast, its own damage loop). Reads only {@link ExplosionData} — callers on either
 * side fold in whatever legacy-DTO extras still apply (e.g. a throwable's {@code Flat_Damage} modifier bonus)
 * before calling {@link #explode}.
 */
public class ExplosionHandler {

	/**
	 * // ponytail: single mutable holder, not a proper DI seam. {@code SteppedProjectileTask} and
	 * {@code ThrowableAction} both predate this handler and neither's constructor is this gate's to change
	 * (the former is gate {@code HI-b}'s; the latter is only ever manually {@code new}'d by
	 * {@code WeaponInteract}, never through the bean graph) — a static accessor to the one {@code @Bean} instance
	 * is the smallest way to reach it from either. Upgrade path: once HI-b's constructor is free to change, thread
	 * this through it as a normal constructor param instead.
	 */
	@Nullable
	private static ExplosionHandler instance;

	/** Hard cap on blocks broken per explosion — a naive full bounding-box scan below this. */
	private static final int MAX_BLOCKS_PER_EXPLOSION = 512;

	/** Obsidian, anvils and the like (1200) stay; stone (6) and everything softer breaks. */
	private static final float TOO_HARD_TO_BLAST = 100F;

	/** Every so many broken blocks one throws pieces: enough to see, and few packets. */
	private static final int BLOCKS_PER_DEBRIS = 6;

	/** Enough to leave the ground, where friction would eat the push. */
	private static final double MIN_UPWARD_PUSH = 0.3;

	/** From this damage on it is drawn as a real explosion. */
	private static final double FULL_BLAST_DAMAGE = 5.0;

	private static final Random RANDOM = new Random();

	private final JavaPlugin          plugin;
	private final WeaponRaytracer     raytracer;
	private final BlockDamageManager  blockDamageManager;
	private final EffectRunner        effectRunner;

	public ExplosionHandler(JavaPlugin plugin, WeaponRaytracer raytracer, BlockDamageManager blockDamageManager,
	                        EffectRunner effectRunner) {
		this.plugin             = plugin;
		this.raytracer          = raytracer;
		this.blockDamageManager = blockDamageManager;
		this.effectRunner       = effectRunner;
		instance                = this;
	}

	@Nullable
	public static ExplosionHandler get() {
		return instance;
	}

	/**
	 * Detonates {@code data} at {@code centre}: cosmetic particle burst, per-victim damage/fire/knockback, an
	 * {@code EXPLOSION} event for each eligible non-living entity ({@link #hitNonLiving}), optional
	 * block damage, {@code ON_EXPLODE}, then (only at {@code depth == 0}) any configured cluster/airstrike
	 * sub-munitions.
	 *
	 * @param depth 0 for the original projectile/throw; 1 for a cluster/airstrike sub-munition — gates recursion,
	 * 		since a sub-munition's own {@link ExplosionData} may still carry the parent's {@code Cluster}/
	 * 		{@code Airstrike} config.
	 */
	public void explode(Weapon weapon, ExplosionData data, Location centre, @Nullable LivingEntity shooter,
	                    int depth) {
		World world = centre.getWorld();
		if (world == null || data.getRadius() <= 0) return;

		double radius = data.getRadius();

		// a molotov bursts, it does not blow up
		if (data.getDamage() >= FULL_BLAST_DAMAGE) {
			AreaVisuals.blast(centre, radius);
		} else {
			ParticleUtil.spawnExplosionBurst(centre);
		}
		if (data.getFireTicks() > 0) {
			ParticleUtil.spawnFireBurst(centre, radius);
		}

		for (Entity entity : world.getNearbyEntities(centre, radius, radius, radius)) {
			if (!(entity instanceof LivingEntity target)) {
				hitNonLiving(weapon, data, shooter, entity, centre);
				continue;
			}
			if (!isEligible(data, shooter, target, centre, DirectHit::inSight)) continue;

			Vector offset = target.getLocation().toVector().subtract(centre.toVector());
			double damage = ExplosionMath.damageAt(data.getShape(), radius, data.getDamage(), offset);

			if (damage > 0) {
				damageVictim(weapon, data, shooter, target, offset, damage);
			}
		}

		if (data.isBlockDamage()) {
			applyBlockDamage(world, centre, data, shooter instanceof Player playerShooter ? playerShooter : null);
		}

		EffectContext effectCtx = EffectContext.builder().weapon(weapon).source(shooter).impact(centre).build();
		effectRunner.run(weapon, EffectHook.ON_EXPLODE, effectCtx);

		if (depth == 0 && shooter != null) {
			spawnCluster(weapon, data, centre, shooter);
			spawnAirstrike(weapon, data, centre, shooter);
		}
	}

	/**
	 * Applies blast damage to one already-eligible victim — damage, {@link WeaponEntityDamageEvent}, knockback and
	 * fire ticks, all gated on whether the damage actually landed (BZ-RT-19). Package-private (not private) so it's
	 * directly unit-testable with a mocked target, without the particle burst / block-damage / cluster-spawn side
	 * effects that surround it in {@link #explode}.
	 * <p>
	 * Mirrors {@code WeaponRaytracerImpl.handleEntityImpact}/{@code IncendiaryAction}/{@code BeamAction}: the old
	 * version fired the event and applied knockback/fire <em>before</em> ever checking whether {@code
	 * target.damage(...)} actually reduced health, so a blocked/no-op blast (invulnerability, a third-party
	 * plugin's {@code EntityDamageEvent} listener) still recorded stats and a false kill claim.
	 * {@code setNoDamageTicks(0)} is likewise new here — without it, a Cluster/Airstrike sub-munition's second
	 * bomblet could be vanilla-blocked by the i-frames the first bomblet's hit just granted.
	 */
	void damageVictim(Weapon weapon, ExplosionData data, @Nullable LivingEntity shooter, LivingEntity target,
	                  Vector offset, double damage) {
		target.setNoDamageTicks(0);
		// absorption counted too: a blast fully soaked by absorption hearts still landed
		double healthBefore = WeaponRaytracerImpl.effectiveHealth(target);

		// Without this flag, WeaponInteract.onEntityDamage cancels the damage whenever the shooter still holds a
		// weapon — mirrors the raytracer's own entity-impact guard exactly. FatalDamageAttribution names this weapon
		// for a death Bukkit fires nested inside a fatal damage() call - the WeaponEntityDamageEvent below only
		// fires after it, too late to credit the kill (BZ-EV-19 x BZ-RT-19).
		WeaponRaytracer.setRaytraceDamageInProgress(true);
		FatalDamageAttribution.set(weapon.getName(), shooter);
		try {
			target.damage(damage, shooter);
		} finally {
			FatalDamageAttribution.clear();
			WeaponRaytracer.setRaytraceDamageInProgress(false);
		}

		boolean damageBlocked = target.isValid() && !target.isDead()
		                        && WeaponRaytracerImpl.effectiveHealth(target) >= healthBefore;
		if (damageBlocked) return;

		if (shooter instanceof Player playerShooter) {
			Bukkit.getPluginManager().callEvent(new WeaponEntityDamageEvent(
					weapon, target, damage, playerShooter, weapon.getName(), DamageKind.EXPLOSION));
		}

		applyKnockback(target, offset, data);

		// Gate HI-a review fix: getNearbyEntities(...) in explode() is a bounding box, not the actual blast shape
		// — gating fire on damage > 0 (which ExplosionMath.damageAt already zeroes outside the shape) keeps a
		// victim standing just outside a sphere/cube blast from catching fire anyway.
		if (data.getFireTicks() > 0) {
			target.setFireTicks(data.getFireTicks());
		}
	}

	/**
	 * A blast on a non-living entity (a minecart car, a boat): the shape, falloff and {@code Exposure} a living victim
	 * at the same spot gets, line of sight aimed at the middle of the entity's box (it has no eyes, and its feet sit on
	 * the ground). It has no health, so like a bullet hit Bartizan only reports it: one {@link DamageKind#EXPLOSION}
	 * {@link WeaponEntityDamageEvent}, no knockback, no fire. A shooter that is not a player gets no event, as for a
	 * living victim. {@code Owner_Immunity} and {@code Ignore_Teams} do not apply: an object is neither the shooter
	 * nor a team member, and a bullet does not check them on one either.
	 */
	void hitNonLiving(Weapon weapon, ExplosionData data, @Nullable LivingEntity shooter, Entity entity,
	                  Location centre) {
		if (!(shooter instanceof Player player) || !isBlastTarget(entity)) return;
		// removed earlier this tick (a rocket's own visual, or by a listener): 1.16.5 can still list it nearby
		if (entity.isDead() || !entity.isValid()) return;
		if (raytracer.getVisualSpawner().isCosmetic(entity.getEntityId())) return;
		if (data.getExposure() == ExplosionData.Exposure.LINE_OF_SIGHT
		    && !DirectHit.inSight(centre, entity.getBoundingBox().getCenter().toLocation(centre.getWorld()))) {
			return;
		}

		Vector offset = entity.getLocation().toVector().subtract(centre.toVector());
		double damage = ExplosionMath.damageAt(data.getShape(), data.getRadius(), data.getDamage(), offset);
		if (damage <= 0) return;

		Bukkit.getPluginManager().callEvent(new WeaponEntityDamageEvent(
				weapon, entity, damage, player, weapon.getName(), DamageKind.EXPLOSION));
	}

	/**
	 * The non-living kinds a blast reports: everything a bullet can hit except what is not an object in the world.
	 * Left out: a dropped item, an experience orb, any projectile (arrows, fireballs, snowballs), a hanging entity
	 * (item frame, painting, leash knot), a falling block, an area effect cloud, display, marker and interaction
	 * entities (named by type, since the 1.16.5 API has no class for them) and anything {@link CosmeticTag} marks. What
	 * stays: minecarts, boats, end crystals, primed TNT and other plugin objects.
	 */
	static boolean isBlastTarget(Entity entity) {
		if (entity instanceof Item || entity instanceof ExperienceOrb || entity instanceof Projectile
		    || entity instanceof Hanging || entity instanceof FallingBlock || entity instanceof AreaEffectCloud) {
			return false;
		}
		String type = entity.getType() == null ? "" : entity.getType().name();
		if (type.endsWith("_DISPLAY") || type.equals("MARKER") || InteractionEntity.matches(entity)) return false;
		return !CosmeticTag.isMarked(entity);
	}

	/**
	 * Pure filter: {@code Owner_Immunity}/{@code Ignore_Teams} skip, then (only for
	 * {@link ExplosionData.Exposure#LINE_OF_SIGHT}) the injected line-of-sight check. Kept static and Bukkit-world
	 * free below the {@code hasLineOfSight} seam so it is unit-testable without a running server.
	 */
	static boolean isEligible(ExplosionData data, @Nullable LivingEntity shooter, LivingEntity target,
	                          Location centre, BiPredicate<Location, Location> hasLineOfSight) {
		if (DamageRules.isProtected(data, shooter, target)) return false;

		if (data.getExposure() == ExplosionData.Exposure.LINE_OF_SIGHT &&
		    !hasLineOfSight.test(centre, target.getEyeLocation())) {
			return false;
		}
		return true;
	}

	/**
	 * Adds a {@code Knockback} falloff vector (mirrors gate {@code HF}'s knockback) pointing away from the blast
	 * centre. A no-op when {@code knockback} is {@code null} or the falloff factor is {@code 0}.
	 */
	private void applyKnockback(LivingEntity target, Vector offset, ExplosionData data) {
		Double knockback = data.getKnockback();
		if (knockback == null) return;

		double dist   = offset.length();
		double factor = DamageMath.explosionKnockbackFactor(knockback, dist, data.getRadius());
		if (factor <= 0) return;

		// away from the middle of the body and always a bit up: measured from the feet, a blast at chest height pushed
		// people into the ground
		Vector direction = offset.clone().setY(offset.getY() + target.getHeight() / 2);
		if (direction.lengthSquared() < 1e-6) direction.setY(1);
		direction.normalize().setY(Math.max(direction.getY(), MIN_UPWARD_PUSH));
		target.setVelocity(target.getVelocity().add(direction.multiply(factor)));
	}

	/**
	 * Breaks every eligible block within {@code Block_Radius} (or the blast radius) through {@link BlockDamageManager},
	 * nearest first, so that {@link #MAX_BLOCKS_PER_EXPLOSION} leaves a smaller hole and not a half one (BZ-RT-29).
	 * They come back by themselves.
	 */
	private void applyBlockDamage(World world, Location centre, ExplosionData data, @Nullable Player player) {
		double       radius  = data.getBlockRadius() > 0 ? data.getBlockRadius() : data.getRadius();
		int          r       = (int) Math.ceil(radius);
		List<Vector> offsets = new ArrayList<>();

		for (int x = -r; x <= r; x++) {
			for (int y = -r; y <= r; y++) {
				for (int z = -r; z <= r; z++) {
					Vector offset = new Vector(x, y, z);
					boolean contains = data.getShape() == Shape.CUBE
					                   ? ExplosionMath.cubeContains(radius, offset)
					                   : ExplosionMath.sphereContains(radius, offset);
					if (contains) offsets.add(offset);
				}
			}
		}
		offsets.sort(Comparator.comparingDouble(Vector::lengthSquared));

		int broken = 0;
		for (Vector offset : offsets) {
			if (broken >= MAX_BLOCKS_PER_EXPLOSION) return;

			Block block = world.getBlockAt(centre.getBlockX() + offset.getBlockX(),
			                               centre.getBlockY() + offset.getBlockY(),
			                               centre.getBlockZ() + offset.getBlockZ());
			if (!isBreakable(block)) continue;

			BlockData looks = block.getBlockData();
			if (!blockDamageManager.breakByBlast(block, player, data.getBlockRestoreTicks())) continue;
			if (broken++ % BLOCKS_PER_DEBRIS == 0) {
				AreaVisuals.debris(block.getLocation().add(0.5, 0.5, 0.5), looks);
			}
		}
	}

	/**
	 * Only whole, plain blocks: what holds something (chest, sign, spawner, ...) would come back empty, and half a door,
	 * bed or piston is worse than none (BZ-RT-28, BZ-RT-33).
	 */
	static boolean isBreakable(Block block) {
		Material type = block.getType();
		if (type.isAir() || block.isLiquid()) return false;
		if (type.getHardness() < 0 || type.getBlastResistance() >= TOO_HARD_TO_BLAST) return false;
		if (block.getState() instanceof TileState) return false;

		BlockData data = block.getBlockData();
		// stairs and trapdoors have an upper and a lower half too, but are one block
		if (data instanceof Bisected) return data instanceof Stairs || data instanceof TrapDoor;
		return !(data instanceof Bed || data instanceof PistonHead || data instanceof Piston piston && piston.isExtended());
	}

	/**
	 * {@code count} sub-projectiles launched outward from the blast centre in random, slightly downward-biased
	 * directions at {@code speed}, staggered by {@code delayTicks}. Each detonates on its own impact like any
	 * other stepped projectile (gate {@code HI-a}, §3) — {@code delayTicks} here only staggers the launch, not a
	 * separate per-bomblet fuse; the projectile's usual impact/maxTicks lifecycle already guarantees it eventually
	 * goes off.
	 */
	private void spawnCluster(Weapon weapon, ExplosionData data, Location centre, LivingEntity shooter) {
		Cluster cluster = data.getCluster();
		if (cluster == null) return;

		for (int i = 0; i < cluster.count(); i++) {
			Vector direction = randomUpwardDirection().multiply(Math.max(0.1, cluster.speed()));
			Bukkit.getScheduler().runTaskLater(plugin,
					() -> WeaponShooting.launch(plugin, raytracer, shooter, weapon, centre.clone(), direction,
					                            effectRunner, 1),
					Math.max(0, cluster.delayTicks()));
		}
	}

	/**
	 * {@code count} projectiles spawned {@code height} blocks above random points within {@code radius} of the
	 * blast centre, launched straight down, after a {@code delayTicks} stagger.
	 */
	private void spawnAirstrike(Weapon weapon, ExplosionData data, Location centre, LivingEntity shooter) {
		Airstrike airstrike = data.getAirstrike();
		if (airstrike == null) return;

		for (int i = 0; i < airstrike.count(); i++) {
			double   angle  = RANDOM.nextDouble() * Math.PI * 2;
			double   dist   = RANDOM.nextDouble() * airstrike.radius();
			Location origin = centre.clone().add(Math.cos(angle) * dist, airstrike.height(), Math.sin(angle) * dist);
			Vector   down   = new Vector(0, -1, 0);

			Bukkit.getScheduler().runTaskLater(plugin,
					() -> WeaponShooting.launch(plugin, raytracer, shooter, weapon, origin, down, effectRunner, 1),
					Math.max(0, airstrike.delayTicks()));
		}
	}

	/**
	 * Gate {@code HI-a} review fix: {@code y} was {@code [0.5, 1.0]} (steeply upward), sending cluster bomblets
	 * straight into the sky where they detonated harmlessly. Biasing {@code y} to {@code [-0.3, 0.3]} spreads them
	 * outward with only a slight up/down tilt so they arc back down (once {@code RaytraceRequest.gravity}, now set
	 * by {@code WeaponShooting#launch}, is applied) instead of flying dead straight.
	 */
	private Vector randomUpwardDirection() {
		double angle = RANDOM.nextDouble() * Math.PI * 2;
		double y     = -0.3 + RANDOM.nextDouble() * 0.6;
		return new Vector(Math.cos(angle), y, Math.sin(angle)).normalize();
	}

}
