package org.luckyraven.bartizan.listener;

import lombok.RequiredArgsConstructor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.luckyraven.bartizan.api.event.WeaponEntityDamageEvent;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.sound.PackCheck;
import org.luckyraven.bartizan.util.ServerTick;
import org.luckyraven.keystone.bean.listener.ListenerHandler;

import java.util.UUID;

/** What the gun sounds have to know beside the shots themselves. */
@ListenerHandler
@RequiredArgsConstructor
public class GunSoundListener implements Listener {

	private final EffectRunner effectRunner;

	// the hit that is being dealt right now
	private Weapon weapon;
	private Player shooter;
	private UUID   victim;
	private long   tick;

	@EventHandler(priority = EventPriority.MONITOR)
	public void onHit(WeaponEntityDamageEvent event) {
		weapon  = event.getWeapon();
		shooter = event.getShooter();
		victim  = event.getEntity().getUniqueId();
		tick    = ServerTick.now();
	}

	@EventHandler
	public void onArmorBreak(PlayerItemBreakEvent event) {
		Player player = event.getPlayer();
		if (weapon == null || tick != ServerTick.now() || !player.getUniqueId().equals(victim)) return;
		if (event.getBrokenItem().getType().name().matches(".*_(HELMET|CHESTPLATE|LEGGINGS|BOOTS)")) {
			effectRunner.getSounds().armorBroke(weapon, shooter, player);
		}
	}

	@EventHandler
	public void onDeath(PlayerDeathEvent event) {
		LivingEntity dead = event.getEntity();
		effectRunner.getSounds().handsFree(dead);
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		effectRunner.getSounds().forget(event.getPlayer());
		PackCheck.loaded(event.getPlayer(), false);
	}

	@EventHandler
	public void onPack(PlayerResourcePackStatusEvent event) {
		switch (event.getStatus()) {
			case SUCCESSFULLY_LOADED -> PackCheck.loaded(event.getPlayer(), true);
			case DECLINED, FAILED_DOWNLOAD -> PackCheck.loaded(event.getPlayer(), false);
			default -> {
			}
		}
	}

}
