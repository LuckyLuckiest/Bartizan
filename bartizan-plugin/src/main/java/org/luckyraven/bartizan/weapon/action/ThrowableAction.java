package org.luckyraven.bartizan.weapon.action;

import org.bukkit.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.npc.NpcSupport;
import org.luckyraven.keystone.timer.CountdownTimer;
import org.luckyraven.keystone.timer.RepeatingTimer;
import org.luckyraven.keystone.util.ParticleUtil;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Detonation;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData.Trigger;
import org.luckyraven.bartizan.api.weapon.dto.ThrowableData;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.event.WeaponShootEvent;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.listener.projectile.CosmeticTag;
import org.luckyraven.bartizan.raytrace.AreaVisuals;
import org.luckyraven.bartizan.raytrace.DirectHit;
import org.luckyraven.bartizan.raytrace.ExplosionHandler;
import org.luckyraven.bartizan.util.EmptyMagSoundGate;
import org.luckyraven.bartizan.util.PotionEffectParser;
import org.luckyraven.bartizan.api.weapon.ThrowableType;
import org.luckyraven.bartizan.api.weapon.ThrowableWeapon;
import org.luckyraven.bartizan.weapon.DamageRules;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.wearable.WearableService;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * bartizan.md §1.6(3) (R1): {@code pendingKillerWeapon} and {@code pendingVehicleExplosionDamage} — the two
 * cross-plugin static maps the original Gangland class used to hand weapon-attribution data to
 * {@code WeaponDeathMessageContributor} and gadget's {@code CarDamageListener} — are deleted, along with the 1-tick
 * cleanup task that drained {@code pendingVehicleExplosionDamage}. Both consumers now read
 * {@link WeaponEntityDamageEvent#weaponName()} / {@link WeaponEntityDamageEvent#kind()} instead: the event is fired
 * once per living target and, since 0.6.3, once per eligible non-living entity, both inside the unified
 * {@code ExplosionHandler} (gate {@code HI-a}). The loop this class used to run for non-living entities is gone: it
 * fired full damage with no falloff, and with the handler's own event it would hit a car twice.
 * <p>
 * Gate {@code HI-a} deletes the vanilla {@code World#createExplosion} blast this class used to fire alongside its
 * own damage loop (and the {@code vanillaBlastImmune} bookkeeping that existed only to undo that blast's own
 * entity damage for a protected victim) — the explosive branch of {@link #detonate} now routes through the same
 * {@code ExplosionHandler} rockets use.
 */
public class ThrowableAction {

	/**
	 * Entity UUIDs currently receiving programmatic explosion damage — used to bypass the event cancel guard. Kept
	 * static so WeaponInteract.onEntityDamage can access it without holding an instance. See {@link MeleeAction}'s
	 * javadoc on its own {@code pendingDamage} field for why this stays static rather than becoming a private
	 * instance field.
	 * <p>
	 * Gate {@code HI-a}: no longer populated. {@code ExplosionHandler#explode} wraps its own {@code target.damage}
	 * call in {@code WeaponRaytracer.setRaytraceDamageInProgress}, which already satisfies
	 * {@code WeaponInteract.onEntityDamage}'s cancel guard — this set's guard-bypass purpose is redundant for the
	 * explosive path. The field itself stays (still referenced by {@code WeaponInteract}, outside this gate's
	 * file list) so nothing that reads it needs to change.
	 */
	public static final Set<UUID> pendingDamage = ConcurrentHashMap.newKeySet();

	/** Half the width a thrown blade hits with. */
	private static final double BLADE_SIZE        = 0.3;
	/** A blade needs no fuse; this is how long it flies and sticks when the file gives none. */
	private static final int    BLADE_LIFE_TICKS  = 100;
	/** The thrower's own body is no target for the first ticks of the flight. */
	private static final int    THROWER_SAFE_TICKS = 5;
	/** The cloud still hides people about this long after the last smoke was sent, so it is sent until then. */
	private static final int    SMOKE_PUFF_TICKS  = 40;
	/** So much smoke at once at the start that the cloud does not have to fill up slowly. */
	private static final int    FIRST_SMOKE_STEPS = 30;

	private final JavaPlugin         plugin;
	private final ThrowableWeapon    weapon;
	private final PluginFireRegistry fireRegistry;
	private final EffectRunner       effectRunner;
	private final WeaponService      weaponService;

	public ThrowableAction(JavaPlugin plugin, ThrowableWeapon weapon, PluginFireRegistry fireRegistry,
	                       EffectRunner effectRunner, WeaponService weaponService) {
		this.plugin        = plugin;
		this.weapon        = weapon;
		this.fireRegistry  = fireRegistry;
		this.effectRunner  = effectRunner;
		this.weaponService = weaponService;
	}

	public void activate(Player player) {
		// BZ-FA-03 follow-up: consumeAmmoIfTracked() below depletes a configured magazine but nothing ever gated
		// on it, so a throwable authored with Ammunition:/Reload: kept throwing on an empty magazine. Mirrors
		// MeleeAction.activate's empty-mag guard (MeleeAction:73), placed before the WeaponShootEvent so a
		// listener never observes an empty-mag "shot". A worn-out throwable is refused the same way (BZ-FA-06).
		if (weapon.isBroken() || weapon.getReloadData() != null && weapon.isMagazineEmpty()) {
			EmptyMagSoundGate.play(plugin, player, weapon, effectRunner);
			return;
		}

		ThrowableData data = weapon.getThrowableData();

		// HK: WeaponShootEvent fired once per trigger pull, before the held stack is decremented below - cancelling
		// costs the caller nothing, matching the "fire before consumption" contract used across the other
		// custom-path actions.
		WeaponShootEvent shootEvent = new WeaponShootEvent(weapon, player);
		Bukkit.getPluginManager().callEvent(shootEvent);
		if (shootEvent.isCancelled()) return;

		consumeAmmoIfTracked(player);
		applyDurabilityOnShot(player);

		// Detonation.Impact_When/Delay_After_Impact (gate HI-a) — everything else about the flight loop below is
		// unchanged; Fuse_Time (the fuseTimer further down) remains the fallback exactly as before when Impact_When
		// is empty (the legacy-parity default ExplosionSectionParser lowers for every throwable that doesn't
		// configure Detonation itself).
		Detonation   detonation = weapon.getExplosionData().getDetonation();
		Set<Trigger> impactWhen = detonation != null ? detonation.impactWhen() : Set.of();
		int          impactDelay = detonation != null ? detonation.delayAfterImpactTicks() : 0;

		if (player.getGameMode() != GameMode.CREATIVE) {
			decrementHeldStack(player);
		}

		World    world  = player.getWorld();
		Location eyeLoc = player.getEyeLocation();

		ItemStack visual = data.getDisplayItem() != null ?
		                   data.getDisplayItem().clone() :
		                   new ItemStack(weapon.getMaterial());
		Item grenade = spawnGrenadeItem(world, eyeLoc, visual);

		Vector throwVec = eyeLoc.getDirection().normalize().multiply(1.2).add(new Vector(0, 0.2, 0));
		grenade.setVelocity(throwVec);

		EffectContext shootCtx = EffectContext.shot(weapon, player, eyeLoc.getDirection()).build();
		effectRunner.run(weapon, EffectHook.ON_SHOOT, shootCtx);

		if (weapon.getRecoilData() != null) {
			weapon.getRecoil().applyRecoil(player);
			weapon.applyPush(player);
		}

		boolean[] wasOnGround       = {false};
		boolean[] stuck             = {false};
		int[]     bounceCount       = {0};
		int[]     bounceCooldown    = {0};
		int[]     tickCount         = {0};
		double[]  prevVelocityLenSq = {throwVec.lengthSquared()};
		boolean[] detonated         = {false};

		// Declared (but not started) before physicsTimer so physicsTimer's own body can cancel it on an early
		// impact-triggered detonation.
		boolean    blade     = isBlade(data, weapon.getExplosionData());
		int        lifeTicks = blade && data.getFuseTime() <= 0 ? BLADE_LIFE_TICKS : data.getFuseTime();
		Location[] lastSpot  = {eyeLoc.clone()};

		CountdownTimer fuseTimer = new CountdownTimer(plugin, 0L, 1L, lifeTicks, null, null, expired -> {
			if (detonated[0]) return;
			detonated[0] = true;
			Location blast = grenade.getLocation();
			grenade.remove();
			detonate(blast, data, player, world);
		});

		RepeatingTimer physicsTimer = new RepeatingTimer(plugin, 1L, time -> {
			if (detonated[0] || grenade.isDead()) {
				time.stop();
				return;
			}

			if (stuck[0]) {
				grenade.setVelocity(new Vector(0, 0, 0));
				ParticleUtil.spawnSmokeTrail(grenade.getLocation());
				return;
			}

			tickCount[0]++;
			if (bounceCooldown[0] > 0) bounceCooldown[0]--;

			if (blade) {
				Location     spot   = grenade.getLocation();
				LivingEntity struck = firstInPath(lastSpot[0], spot, player, tickCount[0]);
				lastSpot[0] = spot;
				if (struck != null) {
					detonated[0] = true;
					time.stop();
					fuseTimer.stop();
					grenade.remove();
					strike(struck, player, spot);
					return;
				}
			}

			boolean onGround   = grenade.isOnGround();
			boolean justLanded = onGround && !wasOnGround[0];

			// Detect wall/ceiling collision: item was moving last tick but velocity
			// is now near-zero without having hit the floor (isOnGround is false).
			// Skip the first tick — the item entity's velocity isn't always reflected by
			// getVelocity() immediately after setVelocity() on the very first tick.
			// Also suppress detection for a few ticks after a bounce so the new bounce
			// velocity has time to register and doesn't trigger a false wall-hit.
			Vector curVel   = grenade.getVelocity();
			double curLenSq = curVel.lengthSquared();
			boolean hitSurface = tickCount[0] > 1 && !onGround && curLenSq < 0.005 && prevVelocityLenSq[0] > 0.01 &&
			                     bounceCooldown[0] == 0;
			// For sticky grenades: also catch angled wall hits where the reflected velocity is
			// reduced but not near-zero. If velocity magnitude squared drops to < 40 % of the
			// previous tick's value, a collision absorbed kinetic energy → stick immediately.
			boolean stickyCollision = data.isSticky() && tickCount[0] > 2 && bounceCooldown[0] == 0 &&
			                          prevVelocityLenSq[0] > 0.05 && curLenSq < prevVelocityLenSq[0] * 0.40;
			prevVelocityLenSq[0] = curLenSq;

			if (justLanded || hitSurface || stickyCollision) {
				if (data.isSticky()) {
					stuck[0] = true;
					grenade.setGravity(false);
					grenade.setVelocity(new Vector(0, 0, 0));
				} else if (data.isBounces() && bounceCount[0] < data.getMaxBounces()) {
					bounceCount[0]++;
					double bounceHeight = Math.max(0.15, throwVec.length() * 0.45 * Math.pow(0.65, bounceCount[0]));
					Vector v            = grenade.getVelocity().clone();
					v.setY(bounceHeight);
					v.setX(v.getX() * 0.85);
					v.setZ(v.getZ() * 0.85);
					grenade.setVelocity(v);
					bounceCooldown[0] = 3;
				}
			}

			// Detonation.Impact_When (gate HI-a): landing OR a wall/ceiling hit (BLOCK — review fix: previously
			// only justLanded counted, so a grenade thrown straight into a wall never detonated on Impact_When:
			// [block]) or entity contact (ENTITY, ignoring the thrower for the first 5 ticks so the grenade
			// doesn't detonate in the thrower's own hitbox at launch — see hasNearbyLivingEntity's javadoc;
			// review fix: this used to also skip the whole ENTITY check for those first 5 ticks via an outer
			// tickCount[0] > 5 guard, making the inner per-tick exclusion dead code and, past tick 5, letting the
			// thrower detonate their own grenade on contact).
			boolean impactTriggered = ((justLanded || hitSurface || stickyCollision) && impactWhen.contains(Trigger.BLOCK)) ||
			                          (impactWhen.contains(Trigger.ENTITY) &&
			                           hasNearbyLivingEntity(grenade, player, tickCount[0]));

			if (impactTriggered) {
				detonated[0] = true;
				time.stop();
				fuseTimer.stop();

				Location blast = grenade.getLocation();
				if (impactDelay > 0) {
					grenade.setVelocity(new Vector(0, 0, 0));
					grenade.setGravity(false);
					new CountdownTimer(plugin, 0L, 1L, impactDelay, null, null, expired -> {
						grenade.remove();
						detonate(blast, data, player, world);
					}).start(false);
				} else {
					grenade.remove();
					detonate(blast, data, player, world);
				}
				return;
			}

			wasOnGround[0] = onGround;
			ParticleUtil.spawnSmokeTrail(grenade.getLocation());
		});

		physicsTimer.start(false);
		fuseTimer.start(false);
	}

	/**
	 * BZ-FA-03: depletes a configured magazine on every throw. Gated on {@code getReloadData() != null}, same as
	 * the {@link MeleeAction}/{@link BiologicalAction} guard, so a throwable authored without an
	 * {@code Ammunition:}/{@code Reload:} section is unaffected. Package-private (rather than inlined into
	 * {@link #activate}) so a unit test can pin this without the rest of {@code activate}'s real-world
	 * grenade/physics setup (world drops, scheduler timers).
	 */
	void consumeAmmoIfTracked(Player player) {
		if (weapon.getReloadData() == null) return;
		weapon.consumeShot();
		weaponService.persistHeldWeapon(weapon, player);
	}

	/**
	 * BZ-FA-06: {@code Durability_On_Shot}, ignored until now for throwables — mirrors GunAction/IncendiaryAction's
	 * own {@code On_Shot} handling. Package-private for the same unit-testability reason as
	 * {@link #consumeAmmoIfTracked}.
	 */
	void applyDurabilityOnShot(Player player) {
		short onShot = weapon.getDurabilityData().getOnShot();
		if (onShot <= 0) return;

		ItemBuilder heldWeapon = weaponService.getHeldWeaponItem(player, weapon);
		if (heldWeapon == null) return;

		weapon.decreaseDurability(heldWeapon, onShot);
		weaponService.replaceHeldWeapon(player, weapon, heldWeapon.build());
	}

	/**
	 * The thrown grenade's display item: never picked up, and cosmetic-tagged so a hopper can't collect it either
	 * (BZ-FA-13). Package-private so a unit test pins the tag without the rest of {@link #activate}.
	 */
	static Item spawnGrenadeItem(World world, Location eyeLoc, ItemStack visual) {
		Item grenade = world.dropItem(eyeLoc, visual);
		grenade.setPickupDelay(Integer.MAX_VALUE);
		// its timer dies with the server, and nothing would ever remove a saved one (BZ-FA-30)
		grenade.setPersistent(false);
		CosmeticTag.mark(grenade);
		return grenade;
	}

	/** No blast radius but damage: the thing itself is the weapon, like the tomahawk (BZ-FA-22). */
	static boolean isBlade(ThrowableData data, @Nullable ExplosionData blast) {
		boolean explosive = data.getType() == null || data.getType() == ThrowableType.EXPLOSIVE;
		return explosive && blast != null && blast.getRadius() <= 0 && blast.getDamage() > 0;
	}

	/**
	 * The first living thing between two spots of the flight. A blade covers more than a block each tick, so only
	 * looking around where it is now would fly past people.
	 */
	@Nullable
	static LivingEntity firstInPath(Location from, Location to, Player thrower, int flightTicks) {
		World  world = to.getWorld();
		Vector path  = to.toVector().subtract(from.toVector());
		double length = path.length();
		if (world == null || length < 1e-6) return null;

		RayTraceResult hit = world.rayTraceEntities(from, path.normalize(), length, BLADE_SIZE, entity ->
				isContact(entity) && !(flightTicks <= THROWER_SAFE_TICKS && entity.equals(thrower)));
		return hit != null && hit.getHitEntity() instanceof LivingEntity living ? living : null;
	}

	/** Somebody a throw can touch: no armour stand, which is decoration, and no spectator. */
	private static boolean isContact(Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof ArmorStand) &&
		       !(entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR);
	}

	/** One thrown hit: asked like every hit, then counted, with its effects. */
	void strike(LivingEntity target, Player thrower, Location impact) {
		if (DamageRules.isProtected(weapon.getExplosionData(), thrower, target)) return;

		double damage = weapon.getExplosionData().getDamage();
		if (weapon.getModifiersData().hasFlatDamage()) {
			damage += weapon.getModifiersData().getFlatDamage().bonus();
		}
		if (!DirectHit.deal(target, damage, thrower, weapon.getName())) return;

		Bukkit.getPluginManager().callEvent(new WeaponEntityDamageEvent(weapon, target, damage, thrower,
		                                                                weapon.getName(), DamageKind.DIRECT));
		effectRunner.run(weapon, EffectHook.ON_HIT, EffectContext.builder().weapon(weapon).source(thrower)
		                                                         .victim(target).impact(impact).damage(damage).build());
		WearableService wearableService = WearableService.resolveLazily();
		if (wearableService != null) {
			wearableService.onHitTaken(target, thrower, damage, effectRunner);
		}
	}

	/**
	 * {@code Detonation.Impact_When: [entity]} contact check — a living entity within 0.6 blocks of the grenade,
	 * excluding the thrower for the first 5 ticks of flight.
	 */
	static boolean hasNearbyLivingEntity(Item grenade, Player thrower, int tickCount) {
		for (Entity nearby : grenade.getNearbyEntities(0.6, 0.6, 0.6)) {
			if (isContact(nearby) && !(tickCount <= THROWER_SAFE_TICKS && nearby.equals(thrower))) return true;
		}
		return false;
	}

	private void decrementHeldStack(Player player) {
		ItemStack held = player.getInventory().getItemInMainHand();

		if (held.getAmount() > 1) {
			held.setAmount(held.getAmount() - 1);
			player.getInventory().setItemInMainHand(held);
			return;
		}

		player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
	}

	private void detonate(Location center, ThrowableData data, Player player, World world) {
		// dispatch on throwable type — only EXPLOSIVE goes through the unified explosion handler
		ThrowableType type = data.getType() != null ? data.getType() : ThrowableType.EXPLOSIVE;
		switch (type) {
			case STUN -> {
				detonateStun(center, data, player, world);
				return;
			}
			case SMOKE -> {
				spawnSmokeCloud(center, data, player, world);
				return;
			}
			case EXPLOSIVE -> { /* fall through to the unified explosion handler below */ }
		}

		ExplosionHandler handler = ExplosionHandler.get();
		if (handler == null) return;

		// Modifiers.Flat_Damage bonus (pre-dates this gate) folded into a clone so ExplosionHandler itself stays
		// ignorant of any per-weapon damage bonus mechanics — mirrors how the old code added it to totalDmg.
		ExplosionData explosionData = weapon.getExplosionData().clone();
		if (weapon.getModifiersData().hasFlatDamage()) {
			explosionData.setDamage(explosionData.getDamage() + weapon.getModifiersData().getFlatDamage().bonus());
		}

		// Non-living entities in range (cars) get their EXPLOSION event from ExplosionHandler.explode since 0.6.3,
		// with the blast's falloff and cover; the full-damage event this method used to fire here would hit a car twice.
		if (explosionData.getFireTicks() > 0) {
			placeTempFire(center, explosionData.getRadius(), explosionData.getFireTicks(), player, world);
		}

		handler.explode(weapon, explosionData, center, player, 0);
	}

	/**
	 * Scatters short-lived {@link Material#FIRE} blocks in a sphere of {@code radius} around {@code center}. Each fire
	 * block is placed only on top of solid blocks (in an air space) and is automatically removed after
	 * {@code fireTicks} ticks so underlying blocks are never consumed.
	 */
	private void placeTempFire(Location center, double radius, int fireTicks, Player thrower, World world) {
		int                          r        = (int) Math.ceil(radius);
		double                       radiusSq = radius * radius;
		List<org.bukkit.block.Block> placed   = new ArrayList<>();

		for (int x = -r; x <= r; x++) {
			for (int y = -r; y <= r; y++) {
				for (int z = -r; z <= r; z++) {
					if (x * x + y * y + z * z > radiusSq) continue;
					org.bukkit.block.Block candidate = world.getBlockAt(
							center.getBlockX() + x,
							center.getBlockY() + y,
							center.getBlockZ() + z);
					if (candidate.getType() != Material.AIR) continue;
					org.bukkit.block.Block below = candidate.getRelative(org.bukkit.block.BlockFace.DOWN);
					if (!below.getType().isSolid()) continue;
					if (fireRegistry.ignite(candidate, thrower)) placed.add(candidate);
				}
			}
		}

		if (!placed.isEmpty()) {
			plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
				for (org.bukkit.block.Block b : placed) {
					if (b.getType() == Material.FIRE) {
						b.setType(Material.AIR);
					}
					fireRegistry.untrack(b);
				}
			}, fireTicks);
		}
	}

	/**
	 * Stun (flashbang) detonation: no damage, no explosion. Renders a convincing flash-bang burst (bright white dust,
	 * explosion emitter, sparks, smoke) and plays a high-pitched bang sound, then applies the configured potion effects
	 * to every living entity within {@code explosionRadius} that can see it, including the thrower: behind a wall
	 * nothing happens, and who looks away gets a shorter part of it (BZ-FA-25).
	 */
	void detonateStun(Location center, ThrowableData data, Player player, World world) {
		double radius = data.getExplosionRadius();
		ParticleUtil.spawnFlashbangBurst(center, radius);

		EffectContext explodeCtx = EffectContext.builder().weapon(weapon).source(player).impact(center).build();
		effectRunner.run(weapon, EffectHook.ON_EXPLODE, explodeCtx);

		List<PotionEffect> effects = PotionEffectParser.parseList(data.getEffects());
		if (effects.isEmpty()) return;

		double radiusSq = radius * radius;

		for (Entity nearby : world.getNearbyEntities(center, radius, radius, radius)) {
			if (!(nearby instanceof LivingEntity target)) continue;
			if (target.getLocation().distanceSquared(center) > radiusSq) continue;
			if (DirectHit.isUntouchable(target) || !DirectHit.inSight(center, target.getEyeLocation())) continue;
			if (!DirectHit.ask(target, player, weapon.getName())) continue;

			double share = flashShare(target.getEyeLocation(), center);
			for (PotionEffect effect : effects) {
				target.addPotionEffect(new PotionEffect(effect.getType(), (int) (effect.getDuration() * share),
				                                        effect.getAmplifier()));
			}
		}
	}

	/** All of it for who looks at the flash, a third for who has it behind them. */
	static double flashShare(Location eye, Location flash) {
		Vector to = flash.toVector().subtract(eye.toVector());
		if (to.lengthSquared() < 1) return 1.0;

		return eye.getDirection().dot(to.normalize()) > 0 ? 1.0 : 1.0 / 3.0;
	}

	/**
	 * Smoke cloud detonation: no damage. Spawns a {@link RepeatingTimer} that keeps a sphere of {@code cloudRadius} (or
	 * {@code explosionRadius} when zero) full of smoke and re-applies the configured potion effects to all living
	 * entities inside the cloud every 10 ticks. The timer self-cancels after {@code cloudDuration} ticks.
	 */
	private void spawnSmokeCloud(Location center, ThrowableData data, Player thrower, World world) {
		List<PotionEffect> effects = PotionEffectParser.parseList(data.getEffects());

		double radius   = data.getCloudRadius() > 0 ? data.getCloudRadius() : data.getExplosionRadius();
		double radiusSq = radius * radius;
		int    duration = data.getCloudDuration();

		// initial detonation burst — sudden outward smoke expansion
		ParticleUtil.spawnSmokeCloudBurst(center, radius);
		AreaVisuals.smoke(center, radius, FIRST_SMOKE_STEPS);

		Map<UUID, Boolean> answers = new HashMap<>();
		int[] elapsed = {0};
		RepeatingTimer cloud = new RepeatingTimer(plugin, 1L, time -> {
			if (elapsed[0] >= duration) {
				time.stop();
				return;
			}
			elapsed[0]++;

			// full all the time; the last puffs fade by themselves when the cloud ends
			if (elapsed[0] <= duration - SMOKE_PUFF_TICKS) AreaVisuals.smoke(center, radius, 1);

			// refresh effects on entities inside the cloud every 10 ticks
			if (elapsed[0] % 10 != 0 || effects.isEmpty()) return;
			for (Entity nearby : world.getNearbyEntities(center, radius, radius, radius)) {
				if (!(nearby instanceof LivingEntity target)) continue;
				if (target.getLocation().distanceSquared(center) > radiusSq) continue;
				if (DirectHit.isUntouchable(target) || !DirectHit.inSight(center, target.getEyeLocation())) continue;
				if (!answers.computeIfAbsent(target.getUniqueId(), id -> smokeAllowed(target, thrower))) continue;
				for (PotionEffect effect : effects) target.addPotionEffect(effect);
			}
		});

		cloud.start(false);
	}

	/**
	 * Asked once for each victim and cloud, and only for real players: to an NPC the question is an attack, and smoke
	 * must not make the thrower wanted.
	 */
	private boolean smokeAllowed(LivingEntity target, Player thrower) {
		if (!(target instanceof Player) || NpcSupport.isNpc(target)) return true;
		return DirectHit.ask(target, thrower, weapon.getName());
	}

}
