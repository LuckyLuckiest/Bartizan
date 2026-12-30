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
 * I will not claim this class as an invention from my side, but it is made by CJCrafter from WeaponMechanics. A
 * brilliant team that created sophisticated and efficient algorithms to make the user experience smooth.
 */
public class FullAutoTask extends Timer {

	/**
	 * These values are implemented as a result of not having hardcoded values from FullAutoTask class implemented by
	 * CJCrafter.
	 *
	 * @see <a
	 * 		href="https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/weapon/shoot/FullAutoTask.java">FullAutoTask
	 * 		class</a>
	 */
	private static final boolean[][] AUTO = new boolean[21][20];

	static {
		for (int shotsPerSecond = 1; shotsPerSecond < AUTO.length; shotsPerSecond++) {
			double    accumulate = 0D;
			boolean[] collection = new boolean[AUTO[shotsPerSecond].length];

			for (int i = 0; i < AUTO[shotsPerSecond].length; i++) {
				accumulate += shotsPerSecond / 20.0 + 0.00000000001;

				if (accumulate < 1.0) continue;

				accumulate -= 1.0;
				collection[i] = true;
			}

			while (!collection[0]) {
				rotateArray(collection);
			}

			System.arraycopy(collection, 0, AUTO[shotsPerSecond], 0, AUTO[shotsPerSecond].length);
		}
	}

	private final JavaPlugin      plugin;
	private final WeaponService   weaponService;
	private final GunWeapon       weapon;
	private final WeaponRaytracer raytracer;
	private final Player          player;
	private final ItemStack       itemStack;
	private final BooleanSupplier triggerHeld;
	private final Runnable        onCancel;
	private final EffectRunner    effectRunner;

	private int     tickIndex;
	private boolean firstTick = true;

	/**
	 * @param triggerHeld asked once per scheduled tick, before anything else - {@code false} ends the burst on that
	 * 		tick. Never asked for the press's own round (see {@link #fireFirstRound()}).
	 */
	public FullAutoTask(JavaPlugin plugin, WeaponService weaponService, GunWeapon weapon, WeaponRaytracer raytracer,
	                    Player player, ItemStack weaponItem, BooleanSupplier triggerHeld, Runnable onCancel,
	                    EffectRunner effectRunner) {
		// Delay 1, not the cooldown: the caller fires the first round synchronously via fireFirstRound() the moment
		// the trigger is pulled, and the scheduled ticks continue the cadence table from index 1.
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

		this.tickIndex = 0;
	}

	private static void rotateArray(boolean[] array) {
		boolean first = array[0];

		System.arraycopy(array, 1, array, 0, array.length - 1);
		array[array.length - 1] = first;
	}

	/**
	 * The press's own round, fired synchronously inside the event that pulled the trigger. Never gated on the hold:
	 * the press is the hold, so a tap shorter than a tick still fires its round.
	 */
	public void fireFirstRound() {
		fireCadenceTick();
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
		// task's first tick - a round here doubled every quick click of a 20-a-second gun. The cadence moves on, so
		// slower guns, which have no round due on this tick, keep theirs.
		if (firstTick) {
			firstTick = false;
			tickIndex++;
			return;
		}

		fireCadenceTick();
	}

	private void fireCadenceTick() {
		int cooldown       = Math.max(1, weapon.getProjectileData().getCooldown());
		int tickValue      = 20 / cooldown;
		int shotsPerSecond = Math.max(1, Math.min(tickValue, 20));

		if (AUTO[shotsPerSecond][tickIndex]) {
			GunAction gunAction = new GunAction(plugin, weaponService, weapon, raytracer, effectRunner);

			gunAction.weaponShoot(player);
		}

		// Advance tick
		tickIndex = (tickIndex + 1) % 20;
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
