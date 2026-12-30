package org.luckyraven.bartizan.raytrace;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.dto.ScopeData;
import org.luckyraven.bartizan.api.weapon.spread.SpreadManager.Stance;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.util.ServerTick;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** What a shooter does at the moment of the shot: walking, sneaking, in the air, and how far the gun is raised. */
public final class ShooterStance {

	/** A player who moved sideways this many ticks ago still counts as walking. */
	private static final int WALK_TICKS = 3;

	private static final Stance AIMING = new Stance(1.0, false, false, false, false);

	private static final Map<UUID, Long> lastWalk = new ConcurrentHashMap<>();

	private ShooterStance() {
	}

	public static void walked(Player player) {
		lastWalk.put(player.getUniqueId(), ServerTick.now());
	}

	public static void forget(UUID player) {
		lastWalk.remove(player);
	}

	/**
	 * Computer players always count as standing: their walking is already in the aim error of their own plugin. With a
	 * sniper rifle they aim, else its hip spread of up to ten degrees lets them hit nothing.
	 */
	public static Stance of(LivingEntity shooter, GunWeapon weapon) {
		// Citizens marks every NPC with this, also those of the type player
		if (!(shooter instanceof Player player) || player.hasMetadata("NPC")) {
			return weapon.getGunClass() == GunClass.SNIPER ? AIMING : Stance.STANDING;
		}

		double aimed = aimed(weapon);
		if (player.isInsideVehicle()) return new Stance(aimed, false, false, false, false);

		Long    walk     = lastWalk.get(player.getUniqueId());
		boolean walking  = walk != null && ServerTick.now() - walk <= WALK_TICKS;
		boolean airborne = !player.isOnGround() || player.isSwimming();
		return new Stance(aimed, player.isSneaking(), walking, player.isSprinting(), airborne);
	}

	/** 0 from the hip, 1 once {@code Aim_Time} is over. A quick look through the scope is not exact yet. */
	private static double aimed(GunWeapon weapon) {
		ScopeData scope = weapon.getScopeData();
		if (scope == null || !scope.isScoped()) return 0.0;

		double aimMillis = weapon.getStats().get(GunStat.AIM_TIME) * 1000;
		return aimMillis <= 0 ? 1.0 : Math.min(1.0, (System.currentTimeMillis() - scope.getScopedAtMillis()) / aimMillis);
	}

}
