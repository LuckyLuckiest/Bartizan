package org.luckyraven.bartizan.weapon.action;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.util.ParticleUtil;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent.DamageKind;
import org.luckyraven.bartizan.api.event.WeaponShootEvent;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.MeleeData;
import org.luckyraven.bartizan.api.event.WeaponRaytraceImpactEvent;
import org.luckyraven.bartizan.api.weapon.modifiers.ModifierHandler;
import org.luckyraven.bartizan.api.raytrace.RaytraceRequest;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.weapon.MeleeWeapon;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.raytrace.DirectHit;
import org.luckyraven.bartizan.raytrace.WeaponRaytracerImpl;
import org.luckyraven.bartizan.wearable.WearableService;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MeleeAction {

	/**
	 * Entity UUIDs currently receiving programmatic melee damage — used to bypass the event cancel guard in
	 * WeaponInteract. Kept static so WeaponInteract.onEntityDamage can access it without holding an instance.
	 *
	 * <p>Deviation from bartizan.md §1.6(3) (recorded bartizan.md §7, task B13): the checklist describes
	 * {@code ThrowableAction}'s own {@code pendingDamage} field as "internal to the weapon module ... keep it as a
	 * private instance field, do not expose it." Read literally that would make it unreadable by
	 * {@code WeaponInteract.onEntityDamage}, which accesses {@code MeleeAction.pendingDamage} /
	 * {@code ThrowableAction.pendingDamage} / {@code IncendiaryAction.pendingDamage} by static class reference today
	 * — there is no per-action instance held anywhere for it to read an instance field from (a fresh action object is
	 * created per swing/throw/burst). Kept exactly as it is today: {@code public static final Set<UUID>}, package
	 * renamed only, so the existing cross-class static-drain pattern in {@code WeaponInteract} keeps working
	 * unchanged.
	 */
	public static final Set<UUID> pendingDamage = ConcurrentHashMap.newKeySet();

	/** How much farther than the nearest victim a second one may stand and still count as beside them. */
	private static final double SIDE_BY_SIDE_DEPTH = 0.5;

	private final MeleeWeapon     weapon;
	private final WeaponRaytracer raytracer;
	private final Map<UUID, Long> cooldowns;
	private final EffectRunner    effectRunner;
	private final WeaponService   weaponService;

	public MeleeAction(MeleeWeapon weapon, WeaponRaytracer raytracer, Map<UUID, Long> cooldowns,
	                   EffectRunner effectRunner, WeaponService weaponService) {
		this.weapon        = weapon;
		this.raytracer     = raytracer;
		this.cooldowns     = cooldowns;
		this.effectRunner  = effectRunner;
		this.weaponService = weaponService;
	}

	/**
	 * Activates a melee swing. Spawns a slash arc regardless of hit.
	 *
	 * @return true if at least one entity was hit
	 */
	public boolean activate(Player player) {
		MeleeData data = weapon.getMeleeData();

		// empty-mag guard — only applies to melee weapons with ammo configured. A worn-out weapon
		// (applyOnHitDurability took it to 0) is refused the same way, like a broken gun (BZ-FA-06).
		if (weapon.isBroken() || weapon.getReloadData() != null && weapon.isMagazineEmpty()) {
			EffectContext emptyCtx = EffectContext.builder().weapon(weapon).source(player).build();
			effectRunner.run(weapon, EffectHook.ON_EMPTY, emptyCtx);
			return false;
		}

		UUID weaponUuid = weapon.getUuid();
		long now        = System.currentTimeMillis();
		long cooldownMs = data.getCooldown() * 50L;

		Long lastSwing = cooldowns.get(weaponUuid);
		if (lastSwing != null && now - lastSwing < cooldownMs) {
			return false;
		}
		cooldowns.put(weaponUuid, now);

		// HK: WeaponShootEvent fired once per trigger pull, before consumption (melee consumes no ammo here —
		// only the cooldown above, which stays claimed on cancel like a missed swing would).
		WeaponShootEvent shootEvent = new WeaponShootEvent(weapon, player);
		Bukkit.getPluginManager().callEvent(shootEvent);
		if (shootEvent.isCancelled()) return false;

		// BZ-FA-03: depletes a configured magazine on every swing. Gated on getReloadData() != null, same as the
		// empty-mag guard above, so a melee weapon authored without Ammunition:/Reload: sections is unaffected. The
		// guard above already guarantees the magazine isn't empty, so consumeShot() always succeeds here.
		if (weapon.getReloadData() != null) {
			weapon.consumeShot();
			weaponService.persistHeldWeapon(weapon, player);
		}

		Vector lookDir = player.getEyeLocation().getDirection().normalize();
		double range   = data.getRange();

		double flatBonus = weapon.getModifiersData().hasFlatDamage()
		                   ? weapon.getModifiersData().getFlatDamage().bonus() : 0.0;
		double baseDmg = data.getDamage() + flatBonus;

		// Multi-ray cone melee swing routed through the unified raytracer. Each ray is short and
		// fat (large hitboxExpansion) so the swing approximates the legacy 60° arc but uses the
		// shared event/modifier pipeline. Whoever one ray hit is left out of the later ones (BZ-FA-34), so a wide
		// entity takes one hit per swing and those rays can reach the person beside it.
		Map<UUID, Double> hitInThisSwing = new HashMap<>(); // victim -> flat distance from the attacker
		Location          eye            = player.getEyeLocation();

		Vector perp1 = lookDir.clone().crossProduct(new Vector(0, 1, 0));
		if (perp1.lengthSquared() < 0.001) {
			perp1 = lookDir.clone().crossProduct(new Vector(1, 0, 0));
		}
		perp1.normalize();
		Vector perp2 = lookDir.clone().crossProduct(perp1).normalize();

		// 5 rays: centre + 4 around it for a forgiving cone (matches the existing 60° feel)
		Vector[] rayDirs = {
				lookDir,
				lookDir.clone().add(perp1.clone().multiply(0.3)).normalize(),
				lookDir.clone().add(perp1.clone().multiply(-0.3)).normalize(),
				lookDir.clone().add(perp2.clone().multiply(0.3)).normalize(),
				lookDir.clone().add(perp2.clone().multiply(-0.3)).normalize()
		};

		for (Vector rayDir : rayDirs) {
			RaytraceRequest request = RaytraceRequest.builder()
			                                         .shooter(player)
			                                         .weapon(weapon)
			                                         .origin(player.getEyeLocation())
			                                         .direction(rayDir)
			                                         .maxDistance(range)
			                                         .baseDamage(baseDmg)
			                                         .hitboxExpansion(0.5)
			                                         .entityFilter(e -> isOpenTarget(e, eye, hitInThisSwing))
			                                         .maxIterations(1)
			                                         .impactHandler(event -> applyMeleeImpact(
														 event, hitInThisSwing, baseDmg, lookDir,
					                                         data.getKnockback()))
			                                         .build();

			raytracer.fireInstant(request);
		}

		boolean hit = !hitInThisSwing.isEmpty();

		// slash effect always plays on swing (not just on hit)
		ParticleUtil.spawnSlashArc(player.getLocation(), lookDir, range * 0.6);

		// swing feedback and recoil always apply on swing
		EffectContext shootCtx = EffectContext.shot(weapon, player, lookDir).build();
		effectRunner.run(weapon, EffectHook.ON_SHOOT, shootCtx);

		if (weapon.getRecoilData() != null) {
			weapon.getRecoil().applyRecoil(player);
			weapon.applyPush(player);
		}

		if (!hit) {
			effectRunner.run(weapon, EffectHook.ON_MISS, shootCtx);
		}

		return hit;
	}

	/**
	 * Applies melee damage to an entity hit by one of the cone rays. Armor piercing raises that one hit, the same way it does for a gun.
	 */
	private void applyMeleeImpact(WeaponRaytraceImpactEvent event, Map<UUID, Double> hitInThisSwing, double baseDmg,
	                              Vector lookDir, double knockback) {
		Entity hitEntity = event.getHitEntity();
		if (!(hitEntity instanceof LivingEntity target)) return;
		if (target.isDead()) return;
		Location eye = event.getShooter().getEyeLocation();
		if (hitInThisSwing.putIfAbsent(target.getUniqueId(), flatDistance(eye, target)) != null) return;
		if (DirectHit.isInGodMode(target)) return;

		Player player = event.getShooter() instanceof Player p ? p : null;
		double healthBefore = WeaponRaytracerImpl.effectiveHealth(target);

		// BZ-FA-33: vanilla protects a victim for 10 ticks, longer than a fast weapon's cooldown
		int protection = target.getNoDamageTicks();
		target.setNoDamageTicks(0);

		// BZ-FA-20: one hit, always by the attacker - a second unsourced hit for the piercing share was swallowed
		// by the first one's hit protection, and got through where the attacker's was refused
		dealPendingDamage(target, ModifierHandler.calculateArmorPiercingDamage(baseDmg, target, weapon), player);

		// If health + absorption didn't decrease, a protection plugin blocked the damage (same "damageBlocked" shape
		// as WeaponRaytracerImpl.handleEntityImpact) — the hit didn't land, so skip the event below.
		boolean damageBlocked = target.isValid() && !target.isDead()
		                        && WeaponRaytracerImpl.effectiveHealth(target) >= healthBefore;

		if (damageBlocked) {
			target.setNoDamageTicks(protection);
		} else {
			// BZ-FA-33: above half of the maximum the server drops the next click on them before any plugin hears of it
			target.setNoDamageTicks(Math.min(target.getNoDamageTicks(), target.getMaximumNoDamageTicks() / 2));
		}

		// HK: canonical WeaponEntityDamageEvent (MELEE) after damage is applied — no per-zone data (melee's cone
		// swing has no single impact point/direction to run HitZone.of against), player shooters only.
		if (player != null && !damageBlocked) {
			Bukkit.getPluginManager().callEvent(
					new WeaponEntityDamageEvent(weapon, target, baseDmg, player, weapon.getName(), DamageKind.MELEE,
					                            null, player.getEyeLocation().distance(event.getImpactPoint())));
		}

		// On_Hit_Taken (gate HL review, §1): this custom impact handler short-circuits WeaponRaytracerImpl's
		// default pipeline before it ever fires the hook, so melee has to fire it itself. MeleeAction was never
		// constructed with a WearableService (see WearableService#resolveLazily's own javadoc).
		WearableService wearableService = WearableService.resolveLazily();
		if (!damageBlocked && wearableService != null) {
			wearableService.onHitTaken(target, player, baseDmg, effectRunner);
		}

		if (damageBlocked || target.isDead() || knockback <= 0) return;
		Vector kb = lookDir.clone().multiply(knockback);
		target.setVelocity(target.getVelocity().add(kb));
	}

	/** Not hit yet by this swing, and beside whoever was: not standing behind them. */
	private static boolean isOpenTarget(Entity entity, Location eye, Map<UUID, Double> hits) {
		if (hits.containsKey(entity.getUniqueId())) return false;
		return hits.isEmpty() || flatDistance(eye, entity) <= Collections.min(hits.values()) + SIDE_BY_SIDE_DEPTH;
	}

	private static double flatDistance(Location eye, Entity entity) {
		Location location = entity.getLocation();
		return Math.hypot(location.getX() - eye.getX(), location.getZ() - eye.getZ());
	}

	/**
	 * BZ-FA-11: {@code pendingDamage} used to be drained only by {@code WeaponInteract.onEntityDamage}, which fires
	 * exclusively on {@link org.bukkit.event.entity.EntityDamageByEntityEvent} — a call with no {@code source}
	 * raises no such event at all, and even a sourced call raises none when
	 * the target is fully invulnerable (creative, {@code EntityDamageEvent} cancelled upstream, ...), so the UUID
	 * was stranded in the static set until the next unrelated hit on that same entity wrongly drained it and
	 * skipped {@code WeaponInteract}'s cancel guard. Draining synchronously in a {@code finally} right after the
	 * damage call returns — regardless of whether an event fired at all — removes the dependency on that
	 * event-based drain entirely.
	 */
	private void dealPendingDamage(LivingEntity target, double amount, @Nullable Player source) {
		pendingDamage.add(target.getUniqueId());
		try {
			if (source != null) target.damage(amount, source);
			else target.damage(amount);
		} finally {
			pendingDamage.remove(target.getUniqueId());
		}
	}

}
