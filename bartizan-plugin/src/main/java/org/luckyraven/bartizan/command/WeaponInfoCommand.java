package org.luckyraven.bartizan.command;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.reload.ReloadType;
import org.luckyraven.bartizan.Bartizan;
import org.luckyraven.keystone.command.CommandMessages;
import org.luckyraven.keystone.command.argument.Argument;
import org.luckyraven.keystone.command.argument.SubArgument;
import org.luckyraven.keystone.command.argument.types.OptionalArgument;
import org.luckyraven.keystone.util.TriConsumer;
import org.luckyraven.keystone.datastructure.JsonFormatter;
import org.luckyraven.keystone.datastructure.Tree;
import org.luckyraven.bartizan.file.BartizanMessages;
import org.luckyraven.bartizan.util.BartizanChatUtil;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.weapon.WeaponManager;
import org.luckyraven.bartizan.configuration.WeaponAddon;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.weapon.dto.AmmunitionData;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

class WeaponInfoCommand extends SubArgument {

	private static final double IRON_ARMOUR = 15;

	private final Bartizan      bartizan;
	private final Tree<Argument> tree;
	private final WeaponManager weaponManager;
	private final WeaponAddon   weaponAddon;

	protected WeaponInfoCommand(Bartizan bartizan, Tree<Argument> tree, Argument parent,
	                            WeaponManager weaponManager,
	                            WeaponAddon weaponAddon) {
		super(bartizan, "info", tree, parent);

		this.bartizan      = bartizan;
		this.tree          = tree;
		this.weaponManager = weaponManager;
		this.weaponAddon   = weaponAddon;

		weaponInfo();
	}

	@Override
	protected TriConsumer<Argument, CommandSender, String[]> action() {
		return (argument, sender, args) -> {
			// Reads the sender's own held item, so unlike the name-arg branch below this one genuinely needs a
			// player (WeaponCommand's user flag no longer gates this for us — see its constructor javadoc).
			Player player = requirePlayer(sender);
			if (player == null) return;

			ItemStack itemStack = player.getInventory().getItemInMainHand();
			Weapon    weapon    = weaponManager.validateAndGetWeapon(player, itemStack);

			if (weapon == null) {
				player.sendMessage(BartizanMessages.INVALID_WEAPON.toString().replace("%args%", itemStack.getType().name()));
				return;
			}

			sendInfo(player, weapon);
		};
	}

	private void weaponInfo() {
		OptionalArgument name = new OptionalArgument(bartizan, tree, (argument, sender, args) -> {
			String weaponName = args[2];
			Weapon weapon     = weaponAddon.getWeapon(weaponName);

			if (weapon == null) {
				sender.sendMessage(BartizanMessages.INVALID_WEAPON.toString().replace("%args%", weaponName));
				return;
			}

			sendInfo(sender, weapon);
		}, sender -> weaponAddon.getWeaponKeys()
				.stream().toList());

		name.setDisplayName("name");

		this.addSubArgument(name);
	}

	@Nullable
	private Player requirePlayer(CommandSender sender) {
		if (sender instanceof Player player) return player;

		sender.sendMessage(CommandMessages.playerOnly());
		return null;
	}

	private void sendInfo(CommandSender sender, Weapon weapon) {
		JsonFormatter jsonFormatter = new JsonFormatter();
		sender.sendMessage(jsonFormatter.formatToJson(BartizanChatUtil.color(buildInfo(weapon)), " ".repeat(3)));

		if (weapon instanceof GunWeapon gun && gun.getGunClass() != null) sendStats(sender, gun);
	}

	/** Every number under Stats, then what they mean in a fight. */
	private void sendStats(CommandSender sender, GunWeapon gun) {
		String fromClass = BartizanMessages.WEAPON_FROM_CLASS.toString()
		                                                     .replace("%class%", gun.getGunClass().getKey());

		gun.getStatNumbers().forEach((key, value) -> sender.sendMessage(
				BartizanMessages.WEAPON_STAT_LINE.toString()
				                                 .replace("%name%", key.substring("Stats.".length()))
				                                 .replace("%value%", value)
				                                 + (gun.getClassValues().contains(key) ? fromClass : "")));

		int hits       = hits(gun, 0);
		int armourHits = hits(gun, IRON_ARMOUR);
		if (hits == 0 || armourHits == 0) return;

		// one hit takes no time; armour never needs fewer hits
		BartizanMessages line = hits > 1 ? BartizanMessages.WEAPON_TIME_TO_KILL :
		                        armourHits > 1 ? BartizanMessages.WEAPON_ONE_HIT_ARMOUR :
		                        BartizanMessages.WEAPON_ONE_HIT;

		sender.sendMessage(line.toString()
		                       .replace("%hits%", String.valueOf(hits))
		                       .replace("%time%", time(gun, hits))
		                       .replace("%armour_hits%", String.valueOf(armourHits))
		                       .replace("%armour_time%", time(gun, armourHits)));
	}

	private static String time(GunWeapon gun, int hits) {
		return String.format(Locale.ROOT, "%.2f", seconds(gun, hits));
	}

	/**
	 * Body shots up close that take 20 health, all pellets together. The armour formula is the normal one of
	 * Minecraft (no toughness), on the armour that is left after {@code Armor_Piercing}, as the raytracer does it.
	 * 0 = this gun does no damage.
	 */
	static int hits(GunWeapon gun, double armour) {
		double damage = gun.getStats().get(GunStat.DAMAGE);
		double left   = armour * (1 - gun.getStats().get(GunStat.ARMOR_PIERCING));
		double taken  = damage * (1 - Math.max(left * 0.2, Math.min(left - damage / 2, 20)) / 25);
		double shot   = taken * gun.getProjectileData().getPellets();

		// the small amount keeps 20 / 4.000000001 at five hits
		return shot > 0 ? (int) Math.ceil(20 / shot - 1e-9) : 0;
	}

	/** From the first hit to the last one, with the pauses between bursts and the reloads. */
	static double seconds(GunWeapon gun, int hits) {
		int rounds = gun.roundsPerPull();
		int last   = hits - 1;
		// a burst of n rounds starts every n + 2 shots, see GunFireDispatcher
		int shots = rounds > 1 ? last / rounds * (rounds + 2) + last % rounds : last;

		return shots * gun.getStats().ticksPerShot() / 20 + reloads(gun, hits) * gun.getReloadSeconds();
	}

	/** Reloads until the last shot has its rounds: full ones, or single ones with {@code Reload_One_By_One}. */
	private static int reloads(GunWeapon gun, int hits) {
		AmmunitionData ammunition = gun.getAmmunitionData();
		ReloadData     reload     = gun.getReloadData();
		int            magazine   = gun.getMagazineSize();
		if (ammunition == null || reload == null || magazine <= 0) return 0;

		int perShot = Math.max(1, gun.getProjectileData().getConsumed());
		int missing = (hits - (magazine + perShot - 1) / perShot) * perShot;
		if (missing <= 0) return 0;

		int gain = Math.max(1, reload.getType() == ReloadType.INSTANT
		                       ? Math.min(ammunition.getRestore(), magazine) : ammunition.getRestore());
		return (missing + gain - 1) / gain;
	}

	private String buildInfo(Weapon weapon) {
		StringBuilder info = new StringBuilder();
		info.append("&7Name&8: &b").append(weapon.getName())
		    .append("\n&7Display Name&8: &b").append(weapon.getDisplayName())
		    .append("\n&7Category&8: &b").append(weapon.getCategory())
		    .append("\n&7Material&8: &b").append(weapon.getMaterial().name())
		    .append("\n&7Custom Model Data&8: &b").append(weapon.getCustomModelData())
		    .append("\n&7Durability&8: &b").append(weapon.getCurrentDurability())
		    .append("&7/&b").append(weapon.getDurability());

		AmmunitionData ammunitionData = weapon.getAmmunitionData();
		if (ammunitionData != null) {
			List<Ammunition> ammoTypes = ammunitionData.getAmmoTypes();
			String ammoTypeLabel = ammoTypes.isEmpty() ? "none" :
			                       // quoted: JsonFormatter breaks the line at an unquoted comma, and ids carry one (7,62)
			                       ammoTypes.stream().map(ammo -> '"' + ammo.getName() + '"')
			                                .collect(Collectors.joining(", "));

			info.append("\n&7Magazine&8: &b").append(weapon.getCurrentMagCapacity())
			    .append("&7/&b").append(weapon.getMagazineSize())
			    .append("\n&7Ammo Type&8: &b").append(ammoTypeLabel);
		}

		ReloadData reloadData = weapon.getReloadData();
		if (reloadData != null) {
			info.append("\n&7Reload Type&8: &b").append(reloadData.getType());
		}

		if (weapon.getCurrentSelectiveFire() != null) {
			info.append("\n&7Selective Fire&8: &b").append(weapon.getCurrentSelectiveFire());
		}

		return info.toString();
	}

}
