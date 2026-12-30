package org.luckyraven.bartizan.raytrace;

import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.combat.CombatEligibility;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;

/**
 * One hit on one living thing, asked first: damage goes through the normal {@code damage(amount, attacker)} call, so
 * every protection plugin has its say, and only a hit that landed may push, burn, blind or infect.
 */
public final class DirectHit {

	/** Small enough to hurt nobody, large enough that a refused hit can be told from a landed one. */
	private static final double ASKING_DAMAGE = 0.001;

	private DirectHit() {
	}

	/**
	 * @return {@code true} when the hit landed. A refused hit leaves the victim's short hit protection as it was.
	 */
	public static boolean deal(LivingEntity target, double damage, @Nullable LivingEntity attacker, String weaponName) {
		if (isInGodMode(target)) return false;

		int protection = target.getNoDamageTicks();
		target.setNoDamageTicks(0);
		double healthBefore = WeaponRaytracerImpl.effectiveHealth(target);

		// the flag keeps WeaponInteract from cancelling the plugin's own damage while the attacker holds a weapon
		WeaponRaytracer.setRaytraceDamageInProgress(true);
		FatalDamageAttribution.set(weaponName, attacker);
		try {
			WeaponRaytracerImpl.damageIgnoringInvulnerability(target, Math.max(damage, ASKING_DAMAGE), attacker);
		} finally {
			FatalDamageAttribution.clear();
			WeaponRaytracer.setRaytraceDamageInProgress(false);
		}

		boolean landed = !target.isValid() || target.isDead() ||
		                 WeaponRaytracerImpl.effectiveHealth(target) < healthBefore;
		if (!landed) target.setNoDamageTicks(protection);
		return landed;
	}

	/**
	 * May {@code attacker} do something to {@code target} that is no damage by itself (blind, slow, infect)? Asked with
	 * a hit too small to feel, which neither pushes nor protects from the next real hit. Nobody has to ask for
	 * themselves.
	 */
	public static boolean ask(LivingEntity target, @Nullable LivingEntity attacker, String weaponName) {
		if (target.equals(attacker)) return true;

		int    protection = target.getNoDamageTicks();
		Vector velocity   = target.getVelocity();
		if (!deal(target, ASKING_DAMAGE, attacker, weaponName)) return false;

		target.setNoDamageTicks(protection);
		target.setVelocity(velocity);
		return true;
	}

	/**
	 * God mode protects a real player from every weapon (BZ-RT-34, the owner's decision). Not left to {@code damage()}:
	 * the game lets an attacker in creative mode through the flag. NPCs keep theirs from their spawn and are shot anyway.
	 */
	public static boolean isInGodMode(LivingEntity target) {
		return target instanceof Player && target.isInvulnerable() && !WeaponRaytracerImpl.isNpc(target);
	}

	/**
	 * Nothing may happen to them: creative, spectator, god mode, or ruled un-hittable by a consumer (knocked down, ...).
	 */
	public static boolean isUntouchable(LivingEntity target) {
		if (isInGodMode(target)) return true;
		if (!(target instanceof Player player)) return false;

		return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR ||
		       !CombatEligibility.resolve().canBeHit(player);
	}

	/** Nothing solid between the two points. Grass, torches and signs are no cover. */
	public static boolean inSight(Location from, Location to) {
		World world = from.getWorld();
		if (world == null) return true;

		Vector path     = to.toVector().subtract(from.toVector());
		double distance = path.length();
		if (distance < 1e-6) return true;

		return world.rayTraceBlocks(from, path.normalize(), distance, FluidCollisionMode.NEVER, true) == null;
	}

}
