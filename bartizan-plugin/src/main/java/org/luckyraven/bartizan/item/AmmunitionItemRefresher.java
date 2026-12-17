package org.luckyraven.bartizan.item;

import lombok.CustomLog;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.ItemBuilder;
import org.luckyraven.keystone.util.ChatUtil;
import org.luckyraven.keystone.item.ItemRefresher;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.ammo.AmmunitionManager;

import java.util.Objects;

/**
 * Rebuilds an ammunition ItemStack into a factory-fresh copy that mirrors what {@link AmmunitionConverter} produces —
 * the same pipeline used by the lootchest drop path. Always builds with {@code player = null} so shop-delivered ammo
 * stacks byte-identically with lootchest-dropped ammo.
 */
@CustomLog
@RequiredArgsConstructor
public class AmmunitionItemRefresher implements ItemRefresher {

	private final AmmunitionManager ammunitionManager;

	@Override
	public boolean canRefresh(ItemStack source) {
		return resolveAmmunition(source) != null;
	}

	@Override
	@Nullable
	public ItemStack refresh(ItemStack source, @Nullable Player context) {
		Ammunition ammunition = resolveAmmunition(source);
		if (ammunition == null) return null;

		return ammunition.buildItem(null, source.getAmount());
	}

	/**
	 * Whether {@code stack}'s {@link Ammunition#NBT_KEY} tag names a registered ammunition on that ammunition's
	 * material ({@link Ammunition#matches}). The vocabulary's ammunition serializer claims only such stacks: {@code ammo}
	 * is a generic tag name another plugin may use (H23).
	 */
	public boolean claims(ItemStack stack) {
		return Ammunition.isAmmunition(stack) && resolveAmmunition(stack) != null;
	}

	@Nullable
	private Ammunition resolveAmmunition(ItemStack source) {
		if (source == null) return null;

		if (Ammunition.isAmmunition(source)) {
			String name = new ItemBuilder(source).getStringTagData(Ammunition.NBT_KEY);
			if (name != null && !name.isEmpty()) {
				Ammunition tagged = ammunitionManager.getAmmunition(name);
				// identity: a registered name on another material is someone else's item, never rebuilt (H23)
				if (tagged != null) return tagged.matches(source) ? tagged : null;

				// Tagged with an ammo id that no longer exists in ammunition.yml (renamed/removed) - fail safe
				// rather than risking a Material+display-name heuristic match onto an unrelated ammo type. The
				// heuristic below is only for a stack with no ammo tag at all.
				log.warn("Ammunition item tagged '{}' has no matching ammunition.yml entry (renamed/removed?) — "
				         + "leaving it unrefreshed", name);
			}
			// any ammo tag that did not name a registered ammunition on its material - a non-text value included,
			// which reads as "" - belongs to someone else: never guessed through the heuristic below (H23)
			return null;
		}

		ItemMeta meta        = source.getItemMeta();
		String   displayName = meta != null && meta.hasDisplayName() ? meta.getDisplayName() : null;

		for (String key : ammunitionManager.getAmmunitionKeys()) {
			Ammunition candidate = ammunitionManager.getAmmunition(key);
			if (candidate == null) continue;
			if (candidate.getMaterial() != source.getType()) continue;

			String candidateName = ChatUtil.color(candidate.getDisplayName());
			if (Objects.equals(candidateName, displayName)) return candidate;
		}
		return null;
	}

}
