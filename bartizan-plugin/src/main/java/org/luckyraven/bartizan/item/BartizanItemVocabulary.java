package org.luckyraven.bartizan.item;

import org.luckyraven.bartizan.api.BartizanItemPredicates;
import org.luckyraven.keystone.item.spi.ItemVocabulary;
import org.luckyraven.keystone.item.spi.ItemVocabularyRegistrar;

/**
 * Bartizan's contribution to the shared item pipeline (bartizan.md §1.3 / §C.3, R6/R7): registers the
 * weapon/ammunition/wearable/attachment converters, serializers and refreshers under the {@code "bartizan"} namespace, so
 * {@code weapon:} / {@code ammo:} / {@code wearable:} / {@code attachment:} item strings keep resolving inside Gangland's loot chests,
 * shops and signs after the split. Reproduces {@code WeaponModuleConfig.java:195-206}'s registration order exactly,
 * with the load-bearing priorities from §C.3: weapon and wearable refreshers at {@code 10} (ahead of Gangland's own
 * {@code uniqueItemRefresher} at {@code 0}), ammunition at the default priority {@code 0}.
 */
public final class BartizanItemVocabulary implements ItemVocabulary {

	private final WeaponConverter          weaponConverter;
	private final AmmunitionConverter      ammunitionConverter;
	private final WearableConverter        wearableConverter;
	private final WeaponItemSerializer     weaponItemSerializer;
	private final AmmunitionItemSerializer ammunitionItemSerializer;
	private final WearableItemSerializer   wearableItemSerializer;
	private final WeaponRefresher          weaponRefresher;
	private final WearableRefresher        wearableRefresher;
	private final AmmunitionItemRefresher  ammunitionItemRefresher;
	private final AttachmentConverter      attachmentConverter;
	private final AttachmentItemSerializer attachmentItemSerializer;

	public BartizanItemVocabulary(WeaponConverter weaponConverter, AmmunitionConverter ammunitionConverter,
	                              WearableConverter wearableConverter, WeaponItemSerializer weaponItemSerializer,
	                              AmmunitionItemSerializer ammunitionItemSerializer,
	                              WearableItemSerializer wearableItemSerializer, WeaponRefresher weaponRefresher,
	                              WearableRefresher wearableRefresher,
	                              AmmunitionItemRefresher ammunitionItemRefresher,
	                              AttachmentConverter attachmentConverter,
	                              AttachmentItemSerializer attachmentItemSerializer) {
		this.weaponConverter          = weaponConverter;
		this.ammunitionConverter      = ammunitionConverter;
		this.wearableConverter        = wearableConverter;
		this.weaponItemSerializer     = weaponItemSerializer;
		this.ammunitionItemSerializer = ammunitionItemSerializer;
		this.wearableItemSerializer   = wearableItemSerializer;
		this.weaponRefresher          = weaponRefresher;
		this.wearableRefresher        = wearableRefresher;
		this.ammunitionItemRefresher  = ammunitionItemRefresher;
		this.attachmentConverter      = attachmentConverter;
		this.attachmentItemSerializer = attachmentItemSerializer;
	}

	@Override
	public String namespace() {
		return "bartizan";
	}

	@Override
	public void contribute(ItemVocabularyRegistrar registrar) {
		registrar.converter("weapon", weaponConverter);
		registrar.converter(new String[] {"ammunition", "ammo"}, ammunitionConverter);
		registrar.converter("wearable", wearableConverter);
		registrar.converter("attachment", attachmentConverter);

		registrar.serializer(WeaponItemPredicates.WEAPON, weaponItemSerializer, 0);
		// H23: "ammo" is a generic tag name - claim only a stack whose tag names a registered ammunition on its material
		registrar.serializer(WeaponItemPredicates.AMMUNITION.and(ammunitionItemRefresher::claims),
		                     ammunitionItemSerializer, 0);
		// WS7-D4 Important-3 fix: excludes an externally-registered key (see WearableItemSerializer#claims) so a
		// foreign plugin's own item is never claimed here - only BartizanItemPredicates.WEARABLE's raw tag check
		// would have.
		registrar.serializer(BartizanItemPredicates.WEARABLE.and(wearableItemSerializer::claims), wearableItemSerializer, 0);

		registrar.serializer(attachmentItemSerializer::claims, attachmentItemSerializer, 0);

		registrar.refresher(weaponRefresher, 10);
		registrar.refresher(wearableRefresher, 10);
		registrar.refresher(ammunitionItemRefresher, 0);
	}

}
