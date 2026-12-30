package org.luckyraven.bartizan.listener.reload;

import org.bukkit.Bukkit;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.combat.CombatEligibility;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.listener.WeaponInteract;
import org.luckyraven.bartizan.scope.SpyglassScopeTask;
import org.luckyraven.bartizan.status.StatusEffectService;
import org.luckyraven.bartizan.api.weapon.dto.HandlingData;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.keystone.util.ActionBarManager;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bug docket BZ-EV-09 (Q-drop half): a plain, non-sneak drop of a scoped weapon leaks the same way the off-hand
 * swap does ({@code WeaponSelectiveFireChangeListenerTest} covers that half) - without a cleanup path, the player
 * stays permanently slowed once the weapon leaves the hand.
 */
@DisplayName("WeaponDroppedListener - BZ-EV-09 scope cleanup on an uncancelled drop")
class WeaponDroppedListenerTest {

	@Test
	@DisplayName("a plain drop of a scoped weapon with no Reload_Data (melee/throwable shape) unscopes it before "
			+ "it leaves the hand")
	void plainDrop_scopedWeapon_unscopesBeforeLeavingHand() {
		WeaponService          weaponService = mock(WeaponService.class);
		JavaPlugin             plugin        = mock(JavaPlugin.class);
		WeaponDroppedListener  listener      = new WeaponDroppedListener(plugin, weaponService);

		Player player = mock(Player.class);
		when(player.isSneaking()).thenReturn(false);

		// getHandlingData()/getReloadData() default null on an unstubbed mock: no Cancel.Drop_Item, no ammo - the
		// drop falls all the way through onPlayerDrop uncancelled (the melee/throwable "no Reload_Data" shape).
		Weapon weapon = mock(Weapon.class);
		when(weapon.getUuid()).thenReturn(UUID.randomUUID()); // consulted by WeaponInteract#clearWeaponState too

		Item      item      = mock(Item.class);
		ItemStack itemStack = mock(ItemStack.class);
		when(item.getItemStack()).thenReturn(itemStack);
		when(weaponService.validateAndGetWeapon(player, itemStack)).thenReturn(weapon);

		PlayerDropItemEvent event = new PlayerDropItemEvent(player, item);

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));

			listener.onPlayerDrop(event);
			listener.onPlayerDropScopeCleanup(event);
		}

		assertFalse(event.isCancelled(), "a melee/throwable weapon with no Cancel.Drop_Item drops normally");
		verify(weapon).unScope(player, false);
	}

	/**
	 * A Q drop is the one way a gun leaves the hand without a holster, quit or death: its live burst and tracking
	 * entries must end with it, not linger until the hold check notices the item is gone.
	 */
	@Test
	@DisplayName("an uncancelled drop clears WeaponInteract's tracking state for the dropped weapon")
	void plainDrop_clearsWeaponInteractTrackingState() throws Exception {
		WeaponService         weaponService = mock(WeaponService.class);
		WeaponDroppedListener listener      = new WeaponDroppedListener(mock(JavaPlugin.class), weaponService);

		// constructing it registers it as WeaponInteract.get()'s target, as in the real bean graph
		WeaponInteract interact = new WeaponInteract(mock(JavaPlugin.class), mock(WeaponService.class),
				mock(WeaponRaytracer.class), mock(PluginFireRegistry.class), CombatEligibility.DEFAULT,
				mock(EffectRunner.class, RETURNS_DEEP_STUBS), mock(BlockDamageManager.class), mock(StatusEffectService.class),
				mock(SpyglassScopeTask.class));

		Player player = mock(Player.class);
		when(player.getUniqueId()).thenReturn(UUID.randomUUID());

		UUID   weaponUuid = UUID.randomUUID();
		Weapon weapon     = mock(Weapon.class);
		when(weapon.getUuid()).thenReturn(weaponUuid);

		Item      item      = mock(Item.class);
		ItemStack itemStack = mock(ItemStack.class);
		when(item.getItemStack()).thenReturn(itemStack);
		when(weaponService.validateAndGetWeapon(player, itemStack)).thenReturn(weapon);

		Field continuousFire = WeaponInteract.class.getDeclaredField("continuousFire");
		continuousFire.setAccessible(true);
		@SuppressWarnings("unchecked")
		Map<UUID, Object> map = (Map<UUID, Object>) continuousFire.get(interact);
		map.put(weaponUuid, new Object());

		listener.onPlayerDropScopeCleanup(new PlayerDropItemEvent(player, item));

		assertFalse(map.containsKey(weaponUuid), "a burst must end with the drop");
	}

	@Test
	@DisplayName("Information.Cancel.Drop_Item keeps the drop cancelled - the weapon never leaves the hand and "
			+ "must not be unscoped")
	void cancelDropItem_weaponNeverLeavesHand_neverUnscoped() {
		WeaponService          weaponService = mock(WeaponService.class);
		JavaPlugin             plugin        = mock(JavaPlugin.class);
		WeaponDroppedListener  listener      = new WeaponDroppedListener(plugin, weaponService);

		Player player = mock(Player.class);
		when(player.isSneaking()).thenReturn(false);

		Weapon       weapon   = mock(Weapon.class);
		HandlingData handling = new HandlingData();
		handling.setCancel(new HandlingData.Cancel(true, false, false, false));
		when(weapon.getHandlingData()).thenReturn(handling);

		Item      item      = mock(Item.class);
		ItemStack itemStack = mock(ItemStack.class);
		when(item.getItemStack()).thenReturn(itemStack);
		when(weaponService.validateAndGetWeapon(player, itemStack)).thenReturn(weapon);

		PlayerDropItemEvent event = new PlayerDropItemEvent(player, item);

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));

			listener.onPlayerDrop(event);
			listener.onPlayerDropScopeCleanup(event);
		}

		assertTrue(event.isCancelled(), "Cancel.Drop_Item must keep the drop cancelled");
		verify(weapon, never()).unScope(any(), anyBoolean());
	}

	/**
	 * Sneaking with an empty magazine and no usable ammo: {@code tryReload} returns {@code false} and no reload starts.
	 * gi=64 made this cancel the drop silently, which read as "sneak-drop reload doesn't work at all" - the player
	 * gets a "No ammunition!" action bar instead and the weapon drops as a normal Q drop would.
	 */
	@Test
	@DisplayName("sneak-dropping with no ammo to reload says so and lets the weapon drop")
	void sneakDrop_noAmmoToReload_warnsAndDrops() {
		WeaponService         weaponService = mock(WeaponService.class);
		JavaPlugin            plugin        = mock(JavaPlugin.class);
		WeaponDroppedListener listener      = new WeaponDroppedListener(plugin, weaponService);

		Player player = mock(Player.class);
		when(player.isSneaking()).thenReturn(true);

		Weapon weapon = mock(Weapon.class);
		when(weapon.getReloadData()).thenReturn(mock(ReloadData.class));
		when(weapon.isMagazineFull()).thenReturn(false);

		Item      item      = mock(Item.class);
		ItemStack itemStack = mock(ItemStack.class);
		when(item.getItemStack()).thenReturn(itemStack);
		when(weaponService.validateAndGetWeapon(player, itemStack)).thenReturn(weapon);
		when(weaponService.tryReload(plugin, player, weapon)).thenReturn(false);

		PlayerDropItemEvent event = new PlayerDropItemEvent(player, item);

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
		     MockedStatic<ActionBarManager> actionBar = mockStatic(ActionBarManager.class)) {
			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));

			listener.onPlayerDrop(event);

			actionBar.verify(() -> ActionBarManager.send(player, "&cNo ammunition!"));
		}

		assertFalse(event.isCancelled(), "a failed no-ammo reload must let the weapon drop");
	}

}
