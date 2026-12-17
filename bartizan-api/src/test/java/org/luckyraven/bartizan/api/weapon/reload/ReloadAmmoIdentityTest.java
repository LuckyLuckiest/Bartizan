package org.luckyraven.bartizan.api.weapon.reload;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.support.FakePlayerInventory;
import org.luckyraven.bartizan.api.support.ItemTagFake;
import org.luckyraven.bartizan.api.weapon.MeleeWeapon;
import org.luckyraven.bartizan.api.weapon.WeaponType;
import org.luckyraven.bartizan.api.weapon.dto.AmmunitionData;
import org.luckyraven.bartizan.api.weapon.dto.MeleeData;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;
import org.luckyraven.bartizan.api.weapon.dto.SoundData;
import org.luckyraven.keystone.item.nbt.NbtBridge;
import org.luckyraven.keystone.timer.SequenceTimer;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase H23 (Keystone 2.0.0, T-20 to T-22): a reload finds, counts and consumes ammunition by identity - the stack's
 * {@code ammo} tag names the registered {@link Ammunition} and the material matches - never by {@code isSimilar} with
 * a freshly built stack. An item NBTAPI tagged before the upgrade keeps its tag in the old root and is never similar
 * to a fresh one; {@link FakePlayerInventory} answers {@code containsAtLeast}/{@code removeItem} as the server does for
 * such a stack (not found, nothing removed). Off hand and armour never feed a reload, as before.
 */
@DisplayName("Reload - ammunition by identity (H23)")
class ReloadAmmoIdentityTest {

	private static final String AMMO = "rifle_ammo";

	private ItemTagFake tags;
	private Ammunition  rifleAmmo;
	private Ammunition  shellAmmo;

	@BeforeEach
	void setUp() {
		tags = new ItemTagFake();
		NbtBridge.install(tags);
		rifleAmmo = probeFree(new Ammunition(AMMO, "&7Rifle Ammo", Material.COAL, 0, List.of()));
		shellAmmo = probeFree(new Ammunition("shell", "&7Shell", Material.IRON_NUGGET, 0, List.of()));
	}

	@AfterEach
	void tearDown() {
		NbtBridge.reset();
	}

	@Test
	@DisplayName("resolveAmmoType picks the first configured type the player carries by tag, old stacks included")
	void resolveAmmoType_findsByIdentity() {
		ItemStack[] slots = FakePlayerInventory.slots();
		slots[4] = old(ammo(Material.COAL, 3, AMMO));

		InstantReload reload = new InstantReload(weaponWith(new AmmunitionData(List.of(shellAmmo, rifleAmmo), 6, 3, 6)),
		                                         shellAmmo);

		assertSame(rifleAmmo, reload.resolveAmmoType(FakePlayerInventory.of(slots), mock(Player.class), 3));
	}

	@Test
	@DisplayName("instant reload consumes exactly Consume_Rate across old and new stacks, storage only, foreign "
	             + "stacks untouched")
	void instant_consumesExactAmountByIdentity() {
		ItemStack[] slots   = FakePlayerInventory.slots();
		ItemStack   weapon  = new ItemStack(Material.IRON_HOE);
		ItemStack   oldAmmo = old(ammo(Material.COAL, 2, AMMO));
		ItemStack   newAmmo = ammo(Material.COAL, 3, AMMO);
		slots[0]  = weapon;
		slots[1]  = oldAmmo;
		slots[3]  = old(ammo(Material.COAL, 7, 7));                 // ammo tag is an int
		slots[5]  = newAmmo;
		slots[8]  = old(ammo(Material.COAL, 9, "unknown_ammo"));    // unregistered name
		slots[9]  = old(ammo(Material.IRON_INGOT, 9, AMMO));        // known name, wrong material
		slots[36] = ammo(Material.COAL, 4, AMMO);                   // armour slot
		slots[FakePlayerInventory.OFF_HAND] = ammo(Material.COAL, 5, AMMO);

		MeleeWeapon   gun    = ReloadStageResumeTest.itemWritesStubbed(
				weaponWith(new AmmunitionData(rifleAmmo, 6, 4, 6)));
		InstantReload reload = ReloadStageResumeTest.weaponStillInInventory(new InstantReload(gun, rifleAmmo));

		runAllStages(reload, FakePlayerInventory.of(slots), 4);

		assertEquals(6, gun.getCurrentMagCapacity(), "the insert stage must commit");
		assertNull(slots[1], "the old stack (2) is used up first");
		assertSame(newAmmo, slots[5]);
		assertEquals(1, newAmmo.getAmount(), "2 + 2 = Consume_Rate 4, exactly");
		assertEquals(7, slots[3].getAmount());
		assertEquals(9, slots[8].getAmount());
		assertEquals(9, slots[9].getAmount());
		assertEquals(4, slots[36].getAmount(), "armour never feeds a reload");
		assertEquals(5, slots[FakePlayerInventory.OFF_HAND].getAmount(), "off hand never feeds a reload");
	}

	@Test
	@DisplayName("instant reload aborts and takes nothing when storage holds less than Consume_Rate, however much "
	             + "sits in the off hand")
	void instant_shortInStorage_takesNothing() {
		ItemStack[] slots = FakePlayerInventory.slots();
		slots[0] = new ItemStack(Material.IRON_HOE);
		slots[1] = old(ammo(Material.COAL, 3, AMMO));
		slots[FakePlayerInventory.OFF_HAND] = ammo(Material.COAL, 10, AMMO);

		MeleeWeapon   gun    = ReloadStageResumeTest.itemWritesStubbed(
				weaponWith(new AmmunitionData(rifleAmmo, 6, 4, 6)));
		InstantReload reload = ReloadStageResumeTest.weaponStillInInventory(new InstantReload(gun, rifleAmmo));

		runAllStages(reload, FakePlayerInventory.of(slots), 4);

		assertEquals(0, gun.getCurrentMagCapacity());
		assertEquals(3, slots[1].getAmount());
		assertEquals(10, slots[FakePlayerInventory.OFF_HAND].getAmount());
	}

	@Test
	@DisplayName("numbered reload counts storage stacks by identity and takes exactly the per-shell amount, in slot "
	             + "order, never the off hand")
	void numbered_countsAndConsumesByIdentity() {
		ItemStack[] slots   = FakePlayerInventory.slots();
		ItemStack   oldAmmo = old(ammo(Material.COAL, 3, AMMO));
		ItemStack   newAmmo = ammo(Material.COAL, 2, AMMO);
		slots[0] = new ItemStack(Material.IRON_HOE);
		slots[1] = oldAmmo;
		slots[2] = newAmmo;
		slots[3] = old(ammo(Material.COAL, 64, 1));                 // ammo tag is an int
		slots[FakePlayerInventory.OFF_HAND] = ammo(Material.COAL, 10, AMMO);

		MeleeWeapon    gun    = ReloadStageResumeTest.itemWritesStubbed(
				weaponWith(new AmmunitionData(rifleAmmo, 6, 2, 1)));
		NumberedReload reload = ReloadStageResumeTest.weaponStillInInventory(new NumberedReload(gun, rifleAmmo, 2));

		// storage holds 5 rifle rounds: two shells of 2 each, the off hand's 10 do not count.
		runAllStages(reload, FakePlayerInventory.of(slots), 4);

		assertEquals(2, gun.getCurrentMagCapacity());
		assertNull(slots[1]);
		assertSame(newAmmo, slots[2]);
		assertEquals(1, newAmmo.getAmount(), "3 + 2 carried, 4 taken");
		assertEquals(64, slots[3].getAmount());
		assertEquals(10, slots[FakePlayerInventory.OFF_HAND].getAmount());
	}

	@Test
	@DisplayName("a reload start converts the matching stacks only, and writes back the slots that changed")
	void reloadStart_migratesMatchingStacksOnly() {
		ItemStack[] slots   = FakePlayerInventory.slots();
		ItemStack   oldAmmo = old(ammo(Material.COAL, 2, AMMO));
		ItemStack   newAmmo = ammo(Material.COAL, 3, AMMO);
		ItemStack   intTag  = old(ammo(Material.COAL, 7, 7));
		ItemStack   unknown = old(ammo(Material.COAL, 9, "unknown_ammo"));
		ItemStack   wrongMat = old(ammo(Material.IRON_INGOT, 9, AMMO));
		ItemStack   offHand = old(ammo(Material.COAL, 5, AMMO));
		slots[0] = new ItemStack(Material.IRON_HOE);
		slots[1] = oldAmmo;
		slots[3] = intTag;
		slots[5] = newAmmo;
		slots[8] = unknown;
		slots[9] = wrongMat;
		slots[FakePlayerInventory.OFF_HAND] = offHand;

		MeleeWeapon     gun       = weaponWith(new AmmunitionData(rifleAmmo, 6, 4, 6));
		InstantReload   reload    = ReloadStageResumeTest.weaponStillInInventory(new InstantReload(gun, rifleAmmo));
		PlayerInventory inventory = FakePlayerInventory.of(slots);

		runAllStages(reload, inventory, 0);

		assertTrue(tags.migrated(oldAmmo));
		assertTrue(tags.migrated(newAmmo));
		assertEquals(List.of(Ammunition.NBT_KEY), tags.migrations.get(0).names());
		assertFalse(tags.isOld(oldAmmo), "the old stack was converted");
		assertFalse(tags.migrated(intTag), "a foreign int tag is never converted");
		assertFalse(tags.migrated(unknown), "an unregistered name is never converted");
		assertFalse(tags.migrated(wrongMat), "a known name on another material is never converted");
		assertFalse(tags.migrated(offHand), "only stacks a reload may consume are converted");
		verify(inventory).setItem(eq(1), same(oldAmmo));
		verify(inventory, never()).setItem(eq(5), any());
	}

	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Runs {@code reload.reload(...)} against a mocked {@link SequenceTimer} and fires the first {@code callbackCount}
	 * registered stage callbacks in order, as the real timer's cascade would.
	 */
	private static void runAllStages(Reload reload, PlayerInventory inventory, int callbackCount) {
		JavaPlugin plugin = mock(JavaPlugin.class);
		Player     player = mock(Player.class);
		when(player.getInventory()).thenReturn(inventory);

		List<Consumer<SequenceTimer>> callbacks = new ArrayList<>();

		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
		     MockedConstruction<SequenceTimer> timerCtor = mockConstruction(SequenceTimer.class,
				     (timerMock, context) -> doAnswer(invocation -> {
					     callbacks.add(invocation.getArgument(1));
					     return null;
				     }).when(timerMock).addIntervalTaskPair(anyLong(), any()))) {

			bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));

			reload.reload(plugin, player, true);

			if (callbackCount > 0) {
				assertEquals(callbackCount, callbacks.size(), "stage callbacks registered");
				SequenceTimer timerMock = timerCtor.constructed().get(0);
				for (int i = 0; i < callbackCount; i++) {
					callbacks.get(i).accept(timerMock);
				}
			}
		}
	}

	private ItemStack ammo(Material material, int amount, Object ammoTag) {
		return tags.tag(new ItemStack(material, amount), Ammunition.NBT_KEY, ammoTag);
	}

	private ItemStack old(ItemStack stack) {
		return tags.markOld(stack);
	}

	/**
	 * A real {@link Ammunition} whose {@code buildItem} returns a placeholder stack: building a real one needs item
	 * meta, which a unit test has no server for. Identity matching never builds a stack.
	 */
	private static Ammunition probeFree(Ammunition ammunition) {
		Ammunition spied = spy(ammunition);
		doReturn(mock(ItemStack.class)).when(spied).buildItem(any(), anyInt());
		return spied;
	}

	private static MeleeWeapon weaponWith(AmmunitionData ammunitionData) {
		MeleeData   melee  = new MeleeData(8.0, 3.0, 10, 0.5);
		ReloadData  reload = ReloadData.builder().cooldown(4)
		                               .type(ReloadType.getType("instant")).build();
		MeleeWeapon weapon = new MeleeWeapon(UUID.randomUUID(), "test_knife", "&fTest Knife", WeaponType.MELEE,
		                                     Material.IRON_HOE, 0, (short) 50, List.of(), false, null, melee, reload,
		                                     ammunitionData);
		weapon.setSoundData(new SoundData());
		weapon.setCurrentMagCapacity(0);
		return weapon;
	}

}
