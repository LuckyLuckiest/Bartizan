package org.luckyraven.bartizan.api.weapon.recoil;

import org.bukkit.entity.Player;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.RecoilData;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.keystone.nms.PacketBridge;

import java.util.Random;

/** The kick of a weapon: every shot turns the view up, and a little to a random side. */
public class RecoilManager {

	/** Sneaking makes the kick 30 percent smaller. */
	private static final double SNEAKING = 0.7;

	private final Weapon weapon;
	private final Random random;

	public RecoilManager(Weapon weapon) {
		this(weapon, new Random());
	}

	RecoilManager(Weapon weapon, Random random) {
		this.weapon = weapon;
		this.random = random;
	}

	public void applyRecoil(Player player) {
		RecoilData data = weapon.getRecoilData();
		if (data == null) return;

		double up = weapon instanceof GunWeapon gun ? gun.getStats().get(GunStat.RECOIL) : data.getUp();
		// the side kick keeps its share when an attachment changes the kick
		double side = data.getUp() > 0 ? data.getSide() * up / data.getUp() : data.getSide();
		if (up == 0 && side == 0) return;

		double part = player.isSneaking() ? SNEAKING : 1.0;
		double yaw  = side * (random.nextDouble() * 2 - 1);

		// Minecraft: a smaller pitch looks further up
		PacketBridge.adapter().relativeCameraRotation(player, (float) (yaw * part), (float) (-up * part));
	}

}
