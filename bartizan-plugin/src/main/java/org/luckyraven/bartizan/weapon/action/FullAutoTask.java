package org.luckyraven.bartizan.weapon.action;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.luckyraven.keystone.timer.Timer;
import org.luckyraven.bartizan.weapon.CircumstanceRules;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.effect.EffectRunner;

import java.util.function.BooleanSupplier;

/**
 * Automatic fire for as long as the trigger is held. It asks the fire clock on every tick; the clock alone decides how
 * fast the gun is ({@link GunFireDispatcher#tryFire}).
 */
public class FullAutoTask extends Timer {

	private final JavaPlugin      plugin;
	private final WeaponService   weaponService;
	private final GunWeapon       weapon;
	private final WeaponRaytracer raytracer;
	private final Player          player;
	private final ItemStack       itemStack;
	private final BooleanSupplier triggerHeld;
	private final Runnable        onCancel;
	private final EffectRunner    effectRunner;

	private boolean firstTick = true;

	/**
	 * @param triggerHeld asked once per scheduled tick, before anything else - {@code false} ends the burst on that
	 * 		tick. Never asked for the press's own round (see {@link #fireFirstRound()}).
	 */
	public FullAutoTask(JavaPlugin plugin, WeaponService weaponService, GunWeapon weapon, WeaponRaytracer raytracer,
	                    Player player, ItemStack weaponItem, BooleanSupplier triggerHeld, Runnable onCancel,
	                    EffectRunner effectRunner) {
		// the caller fires the first round via fireFirstRound() the moment the trigger is pulled
		super(plugin, 1L, 1L);

		this.plugin        = plugin;
		this.weaponService = weaponService;
		this.weapon        = weapon;
		this.raytracer     = raytracer;
		this.player        = player;
		this.itemStack     = weaponItem;
		this.triggerHeld   = triggerHeld;
		this.onCancel      = onCancel;
		this.effectRunner  = effectRunner;

	}

	/**
	 * The press's own round, fired synchronously inside the event that pulled the trigger. Never gated on the hold:
	 * the press is the hold, so a tap shorter than a tick still fires its round.
	 */
	public void fireFirstRound() {
		fireIfDue();
	}

	@Override
	public void run() {
		// The trigger first: a released trigger ends the burst even on a tick the cadence would not fire on.
		if (!triggerHeld.getAsBoolean()) {
			cancel();
			return;
		}

		// Shoot.Circumstance is only checked on the press that starts this task otherwise — re-check it every tick
		// so sustained AUTO fire stops the moment a circumstance goes from allowed to denied mid-burst (e.g.
		// Sprinting: deny on a weapon that started firing while merely walking).
		if (!itemStack.hasItemMeta() || weapon.isReloading() || CircumstanceRules.firstDenied(player, weapon) != null) {
			cancel();
			return;
		}

		// BZ-FA-27: the release of even the shortest click arrives one tick after the press, just too late for this
		// task's first tick - a round here doubled every quick click of a 20-a-second gun.
		if (firstTick) {
			firstTick = false;
			return;
		}

		fireIfDue();
	}

	private void fireIfDue() {
		if (!GunFireDispatcher.tryFire(weapon, 0)) return;

		new GunAction(plugin, weaponService, weapon, raytracer, effectRunner).weaponShoot(player);
	}

	/**
	 * Routed through {@link #stop()} so {@code onCancel} runs exactly once: Keystone 1.11.2+ {@code Timer.cancel()}
	 * already calls {@code stop()} on a started timer, which ran {@code onCancel} a second time.
	 */
	@Override
	public void cancel() {
		stop();
	}

	@Override
	public void stop() {
		onCancel.run();
		super.stop();
	}

}
