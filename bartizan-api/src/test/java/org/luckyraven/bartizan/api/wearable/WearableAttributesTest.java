package org.luckyraven.bartizan.api.wearable;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.dto.HandlingData.AttributeEntry;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A piece with {@code Attributes:} keeps the armour points its material has by itself. The {@link ItemMeta} here
 * answers as Spigot's does: a new item has no modifier list, and a modifier whose id is already on the item is
 * refused, whatever attribute it is for. The server gives all default modifiers of one piece the same id.
 */
class WearableAttributesTest {

	private static final AttributeModifier.Operation ADD = AttributeModifier.Operation.ADD_NUMBER;

	private final Multimap<Attribute, AttributeModifier> onItem = ArrayListMultimap.create();

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		BukkitRegistryFixture.install();
	}

	private ItemStack spigotItem() {
		ItemMeta meta = mock(ItemMeta.class);
		when(meta.hasAttributeModifiers()).thenAnswer(call -> !onItem.isEmpty());
		when(meta.getAttributeModifiers(any(Attribute.class))).thenAnswer(call -> {
			if (onItem.isEmpty()) throw new NullPointerException("this.attributeModifiers is null");
			return onItem.containsKey(call.<Attribute>getArgument(0)) ?
			       List.copyOf(onItem.get(call.getArgument(0))) : null;
		});
		when(meta.addAttributeModifier(any(), any())).thenAnswer(call -> {
			AttributeModifier added = call.getArgument(1);
			if (onItem.values().stream().anyMatch(on -> on.getUniqueId().equals(added.getUniqueId()))) {
				throw new IllegalArgumentException("Cannot register AttributeModifier. Modifier is already applied! " + added);
			}
			return onItem.put(call.getArgument(0), added);
		});
		ItemStack item = mock(ItemStack.class);
		when(item.getItemMeta()).thenReturn(meta);
		return item;
	}

	private static Wearable piece(Material material, AttributeEntry... attributes) {
		return Wearable.builder().material(material).wearableKey("test_piece").attributes(List.of(attributes)).build();
	}

	private List<Double> amounts(Attribute attribute) {
		return onItem.get(attribute).stream().map(AttributeModifier::getAmount).sorted().toList();
	}

	@Test
	@DisplayName("hazmat_chest: the configured 4 armour come on top of the leather chestplate's own 3")
	void configuredArmour_isAddedToTheMaterialsOwn() {
		ItemStack item = spigotItem();

		piece(Material.LEATHER_CHESTPLATE, new AttributeEntry(Attribute.GENERIC_ARMOR, ADD, 4.0)).stampAttributes(item);

		assertEquals(List.of(3.0, 4.0), amounts(Attribute.GENERIC_ARMOR));
		assertEquals(List.of(), amounts(Attribute.GENERIC_ARMOR_TOUGHNESS), "leather has none, so none is written");
		onItem.values().forEach(modifier -> assertEquals(EquipmentSlot.CHEST, modifier.getSlot()));
	}

	@Test
	@DisplayName("netherite has three values of its own, and all three stay")
	void everyOwnValue_isKept() {
		ItemStack item = spigotItem();

		piece(Material.NETHERITE_HELMET,
		      new AttributeEntry(Attribute.GENERIC_MOVEMENT_SPEED, AttributeModifier.Operation.ADD_SCALAR, 0.05))
				.stampAttributes(item);

		assertEquals(List.of(3.0), amounts(Attribute.GENERIC_ARMOR));
		assertEquals(List.of(3.0), amounts(Attribute.GENERIC_ARMOR_TOUGHNESS));
		assertEquals(List.of(0.1), amounts(Attribute.GENERIC_KNOCKBACK_RESISTANCE));
		assertEquals(List.of(0.05), amounts(Attribute.GENERIC_MOVEMENT_SPEED));
	}

	@Test
	@DisplayName("everything is written in one step: Paper 1.21 drops modifiers that equal the material's own, so they "
			+ "cannot be put on first and added to later")
	void writtenInOneStep() {
		ItemStack item = spigotItem();

		piece(Material.IRON_BOOTS, new AttributeEntry(Attribute.GENERIC_ARMOR, ADD, 1.0)).stampAttributes(item);

		verify(item, times(1)).setItemMeta(any());
		assertEquals(List.of(1.0, 2.0), amounts(Attribute.GENERIC_ARMOR));
	}

	@Test
	@DisplayName("the server's own answer: one id for all values, zeros included - amounts are kept, zeros are not")
	void serverDefaults_shareOneId() {
		UUID                                   shared   = UUID.fromString("9f3d476d-c118-4544-8365-64846904b48e");
		Multimap<Attribute, AttributeModifier> defaults = ArrayListMultimap.create();
		defaults.put(Attribute.GENERIC_ARMOR, new AttributeModifier(shared, "Armor modifier", 3.0, ADD, EquipmentSlot.CHEST));
		defaults.put(Attribute.GENERIC_ARMOR_TOUGHNESS,
		             new AttributeModifier(shared, "Armor toughness", 0.0, ADD, EquipmentSlot.CHEST));

		assertEquals(List.of(new AttributeEntry(Attribute.GENERIC_ARMOR, ADD, 3.0)), Wearable.entriesOf(defaults));
	}

	@Test
	@DisplayName("a piece without Attributes: is left alone, the server applies the material's own points")
	void noAttributes_nothingWritten() {
		ItemStack item = spigotItem();

		piece(Material.DIAMOND_CHESTPLATE).stampAttributes(item);

		assertEquals(0, onItem.size());
	}

}
