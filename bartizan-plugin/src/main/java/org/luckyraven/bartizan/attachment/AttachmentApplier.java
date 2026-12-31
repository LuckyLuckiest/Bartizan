package org.luckyraven.bartizan.attachment;

import org.luckyraven.bartizan.api.attachment.GunAttachments;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.dto.ScopeData;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.StatChange;
import org.luckyraven.bartizan.configuration.WeaponAddon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** The only place that turns attachments into the numbers of a gun. */
public final class AttachmentApplier {

	private AttachmentApplier() {
	}

	/**
	 * Works the gun out again, always from its file, when its item carries other attachments than at the last use.
	 *
	 * @param onItem what the item says; a missing or unfitting attachment stays in the list and changes nothing
	 *
	 * @return {@code true} when the numbers were worked out again
	 */
	public static boolean apply(GunWeapon gun, GunWeapon template, Map<AttachmentPlace, String> onItem,
	                            Function<String, Optional<Attachment>> files) {
		List<String> names = List.copyOf(onItem.values());
		if (names.equals(gun.getAttachments().names())) return false;

		// a running reload counts on its numbers, and leaving the scope has to take away what entering it gave
		ScopeData scope = gun.getScopeData();
		if (gun.isReloading() || scope != null && scope.isScoped()) return false;

		ScopeData        plain       = template.getScopeData();
		List<StatChange> changes     = new ArrayList<>();
		List<String>     lines       = new ArrayList<>();
		boolean          nightVision = plain != null && plain.isNightVision();
		int              look        = 0;

		for (Map.Entry<AttachmentPlace, String> entry : onItem.entrySet()) {
			Attachment attachment = files.apply(entry.getValue()).orElse(null);
			if (attachment == null || attachment.place() != entry.getKey() || !attachment.fits(gun.getName())) continue;

			changes.addAll(attachment.changes());
			if (!attachment.gunLine().isEmpty()) lines.add(attachment.gunLine());
			if (attachment.gunCustomModelData() > 0) look = attachment.gunCustomModelData();
			if (attachment.nightVision() != null) nightVision = attachment.nightVision();
		}

		gun.setStats(template.getStats().with(changes));
		WeaponAddon.applyDrawTime(gun);
		if (scope != null && plain != null) {
			boolean zooms = changes.stream().anyMatch(change -> change.stat() == GunStat.ZOOM);
			scope.setLevel(zooms ? (int) Math.round(gun.getStats().get(GunStat.ZOOM)) : plain.getLevel());
			scope.setNightVision(nightVision);
		}
		gun.setAttachments(new GunAttachments(names, lines, look));
		return true;
	}

}
