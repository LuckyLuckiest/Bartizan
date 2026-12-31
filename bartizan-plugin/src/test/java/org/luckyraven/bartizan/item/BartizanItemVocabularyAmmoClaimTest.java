package org.luckyraven.bartizan.item;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.ammo.AmmunitionManager;
import org.luckyraven.bartizan.api.ammo.Ammunition;
import org.luckyraven.bartizan.api.support.ItemTagFake;
import org.luckyraven.keystone.item.ItemConverter;
import org.luckyraven.keystone.item.ItemRefresher;
import org.luckyraven.keystone.item.ItemSerializer;
import org.luckyraven.keystone.item.nbt.NbtBridge;
import org.luckyraven.keystone.item.spi.ItemVocabularyRegistrar;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Phase H23 (T-21, T-39): {@code ammo} is a generic tag name. The vocabulary's ammunition serializer claims a stack
 * only when its tag names a registered ammunition on that ammunition's material, so another plugin's item carrying
 * an {@code ammo} tag is never described, valued or rebuilt as Bartizan ammunition. Stacks tagged before the upgrade
 * are claimed like new ones.
 */
@DisplayName("BartizanItemVocabulary - ammunition claim by identity (H23)")
class BartizanItemVocabularyAmmoClaimTest {

	private ItemTagFake          tags;
	private Predicate<ItemStack> ammoClaim;

	@BeforeEach
	void setUp() {
		tags = new ItemTagFake();
		NbtBridge.install(tags);

		AmmunitionManager manager = new AmmunitionManager();
		manager.register("rifle_ammo", new Ammunition("rifle_ammo", "&7Rifle", Material.COAL, 0, List.of()));

		AmmunitionItemSerializer serializer = new AmmunitionItemSerializer();
		BartizanItemVocabulary vocabulary = new BartizanItemVocabulary(
				mock(WeaponConverter.class), mock(AmmunitionConverter.class), mock(WearableConverter.class),
				mock(WeaponItemSerializer.class), serializer, mock(WearableItemSerializer.class),
				mock(WeaponRefresher.class), mock(WearableRefresher.class), new AmmunitionItemRefresher(manager),
				mock(AttachmentConverter.class), mock(AttachmentItemSerializer.class));

		Map<ItemSerializer, Predicate<ItemStack>> claims = new HashMap<>();
		vocabulary.contribute(new ItemVocabularyRegistrar() {
			@Override
			public void converter(String type, ItemConverter converter) {
			}

			@Override
			public void converter(String[] aliases, ItemConverter converter) {
			}

			@Override
			public void serializer(Predicate<ItemStack> claim, ItemSerializer itemSerializer, int priority) {
				claims.put(itemSerializer, claim);
			}

			@Override
			public void refresher(ItemRefresher refresher, int priority) {
			}
		});
		ammoClaim = claims.get(serializer);
		assertNotNull(ammoClaim);
	}

	@AfterEach
	void tearDown() {
		NbtBridge.reset();
	}

	@Test
	@DisplayName("old and new stacks of a registered ammunition are claimed")
	void ownAmmoClaimed() {
		assertTrue(ammoClaim.test(stack(Material.COAL, "rifle_ammo")));
		assertTrue(ammoClaim.test(tags.markOld(stack(Material.COAL, "rifle_ammo"))));
	}

	@Test
	@DisplayName("an int tag and an unknown name are not claimed")
	void foreignAmmoTagsNotClaimed() {
		assertFalse(ammoClaim.test(stack(Material.COAL, 7)));
		assertFalse(ammoClaim.test(stack(Material.COAL, "other_plugin_ammo")));
	}

	@Test
	@DisplayName("a registered name on another material is still claimed, as in 0.6.2")
	void registeredNameOnOtherMaterialClaimed() {
		assertTrue(ammoClaim.test(stack(Material.IRON_INGOT, "rifle_ammo")));
	}

	private ItemStack stack(Material material, Object ammoTag) {
		return tags.tag(new ItemStack(material, 4), Ammunition.NBT_KEY, ammoTag);
	}

}
