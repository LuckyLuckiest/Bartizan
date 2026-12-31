package org.luckyraven.bartizan.attachment;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Puts attachments on guns and takes them off. Every way to do it goes through here, so none is doubled or lost. */
public final class AttachmentService {

	/** In the order of the checks. */
	public enum Answer {
		DONE,
		/** No gun, or more than one in the slot. */
		NOT_A_GUN,
		WRONG_GUN,
		PLACE_TAKEN,
		RELOADING,
		CREATIVE,
		NO_ROOM,
		/** The gun or the attachment is not where it was. */
		NOT_THERE
	}

	/** @param gun the gun with it, {@code null} unless {@link Answer#DONE}
	 *  @param cursor what is left on the cursor, {@code null} for nothing */
	public record PutOn(Answer answer, @Nullable ItemStack gun, @Nullable ItemStack cursor) {
	}

	private final WeaponService   weapons;
	private final AttachmentAddon attachments;

	public AttachmentService(WeaponService weapons, AttachmentAddon attachments) {
		this.weapons     = weapons;
		this.attachments = attachments;
	}

	/** Whether this is one gun, not a knife and not a grenade. */
	public boolean isGun(@Nullable ItemStack item) {
		return item != null && item.getAmount() == 1 && WeaponService.getWeaponUUID(item) != null &&
		       weapons.getWeaponTemplate(weapons.getHeldWeaponName(item)) instanceof GunWeapon;
	}

	/** Whether the page has something to show for this gun: something is on it, or something could be. */
	public boolean hasPlaces(ItemStack gun) {
		String name = weapons.getHeldWeaponName(gun);
		return !AttachmentTag.names(gun).isEmpty() || attachments.all().stream().anyMatch(one -> one.fits(name));
	}

	/** Neither item is changed; the caller writes the answer into the slot and onto the cursor. */
	public PutOn putOn(Player player, @Nullable ItemStack gun, @Nullable ItemStack cursor) {
		if (!isGun(gun)) return refuse(Answer.NOT_A_GUN);

		Attachment attachment = attachments.get(AttachmentTag.nameOf(cursor)).orElse(null);
		if (attachment == null || !attachment.fits(weapons.getHeldWeaponName(gun))) return refuse(Answer.WRONG_GUN);
		if (AttachmentTag.names(gun).containsKey(attachment.place())) return refuse(Answer.PLACE_TAKEN);
		if (isReloading(gun)) return refuse(Answer.RELOADING);
		if (player.getGameMode() == GameMode.CREATIVE) return refuse(Answer.CREATIVE);

		leaveScope(player, gun);
		ItemStack changed = gun.clone();
		AttachmentTag.put(changed, attachment.place(), cursor);
		weapons.syncItem(changed, player);

		ItemStack left = cursor.clone();
		left.setAmount(cursor.getAmount() - 1);
		return new PutOn(Answer.DONE, changed, left.getAmount() > 0 ? left : null);
	}

	private static PutOn refuse(Answer answer) {
		return new PutOn(answer, null, null);
	}

	/**
	 * Takes one attachment off the gun in {@code slot} and gives it to the player. The slot is read again, because the
	 * player can move things while the page is open; the gun is never looked for elsewhere.
	 */
	public Answer takeOff(Player player, int slot, UUID gunId, AttachmentPlace place, String name) {
		if (player.getGameMode() == GameMode.CREATIVE) return Answer.CREATIVE;

		PlayerInventory inventory  = player.getInventory();
		ItemStack       gun        = inventory.getItem(slot);
		Attachment      attachment = attachments.get(name).orElse(null);
		if (attachment == null || !isGun(gun) || !gunId.equals(WeaponService.getWeaponUUID(gun)) ||
		    !name.equals(AttachmentTag.names(gun).get(place))) return Answer.NOT_THERE;
		if (isReloading(gun)) return Answer.RELOADING;

		ItemStack loose = AttachmentTag.peek(gun, place, attachment);
		if (loose == null) return Answer.NOT_THERE;
		if (!hasRoom(inventory, loose)) return Answer.NO_ROOM;

		leaveScope(player, gun);
		ItemStack changed = gun.clone();
		AttachmentTag.remove(changed, place);
		weapons.syncItem(changed, player);

		inventory.setItem(slot, changed);
		inventory.addItem(loose).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
		return Answer.DONE;
	}

	/** The loose items that are on this gun, in the order of the places; those without a file are left out. */
	public List<ItemStack> looseItems(@Nullable ItemStack gun) {
		List<ItemStack> items = new ArrayList<>();
		AttachmentTag.names(gun).forEach((place, name) -> attachments.get(name)
				.map(attachment -> AttachmentTag.peek(gun, place, attachment)).ifPresent(items::add));
		return items;
	}

	/** A new gun without it; {@code null} when it is not on this gun, its file is missing or the gun is reloading. */
	@Nullable
	public ItemStack without(@Nullable ItemStack gun, String name) {
		if (!isGun(gun) || isReloading(gun) || attachments.get(name).isEmpty()) return null;

		for (Map.Entry<AttachmentPlace, String> entry : AttachmentTag.names(gun).entrySet()) {
			if (!entry.getValue().equals(name)) continue;

			ItemStack changed = gun.clone();
			AttachmentTag.remove(changed, entry.getKey());
			weapons.syncItem(changed, null);
			return changed;
		}
		return null;
	}

	private boolean isReloading(ItemStack gun) {
		Weapon live = weapons.peekWeapon(gun);
		return live != null && live.isReloading();
	}

	/** The gun keeps its zoom while it aims, so it has to stop first. */
	private void leaveScope(Player player, ItemStack gun) {
		Weapon live = weapons.peekWeapon(gun);
		if (live != null) live.unScope(player, false);
	}

	private static boolean hasRoom(PlayerInventory inventory, ItemStack item) {
		for (ItemStack slot : inventory.getStorageContents()) {
			if (slot == null || slot.getType().isAir()) return true;
			if (slot.isSimilar(item) && slot.getAmount() < slot.getMaxStackSize()) return true;
		}
		return false;
	}

}
