package org.luckyraven.bartizan.api.item;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Cross-plugin item helpers for weapon ItemStacks (bartizan.md §1.6(9)) - implemented by
 * {@code WeaponItemApiImpl}, the source for each method noted there:
 * <ul>
 *   <li>{@link #buildItem(String)} - {@code WeaponService.createTransientWeapon} + {@code buildItem}</li>
 *   <li>{@link #isValidWeaponName(String)} - {@code WeaponService.getWeaponTemplate != null}</li>
 *   <li>{@link #isSameWeapon(ItemStack, ItemStack)} - {@code WeaponService.compare(w1, w2) == 0}</li>
 *   <li>{@link #cleanDisplayName(ItemStack)} - {@code WeaponShopDisplayNameProvider}</li>
 * </ul>
 *
 * <p>{@link #buildItem(String)} must reproduce the throwable-UUID determinism rule
 * ({@code UUID.nameUUIDFromBytes("throwable:" + name)}) or throwables stop stacking.
 */
public interface WeaponItemApi {

	/** @return the item for a fresh transient weapon of that name, or {@code null} when no weapon has that name. */
	@Nullable
	ItemStack buildItem(String weaponName);

	boolean isValidWeaponName(String name);

	boolean isSameWeapon(ItemStack a, ItemStack b);

	String cleanDisplayName(ItemStack item);

	/**
	 * @return copies of the attachments on this gun, in the order muzzle, sight, grip, magazine, with the tags and lines
	 * other plugins gave them; empty for everything else. An attachment whose file is gone is left out.
	 */
	List<ItemStack> attachments(@Nullable ItemStack gun);

	/**
	 * @return a new gun without that attachment, the given one stays as it is; {@code null} when it is not on this gun,
	 * or may not come off now (its file is missing, or a reload is running). The caller then leaves the gun as it is.
	 */
	@Nullable
	ItemStack removeAttachment(@Nullable ItemStack gun, String name);

	/** @return the name of a loose attachment, {@code null} for every other item. */
	@Nullable
	String attachmentName(@Nullable ItemStack item);

}
