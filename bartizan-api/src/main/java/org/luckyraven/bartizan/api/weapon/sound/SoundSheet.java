package org.luckyraven.bartizan.api.weapon.sound;

import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** All sounds of one weapon. It never changes, so every copy of the weapon shares it. */
public final class SoundSheet {

	public static final SoundSheet SILENT = new SoundSheet(Map.of(), Map.of(), 0, 0, 0);

	private final Map<SoundMoment, List<SoundLayer>> layers = new EnumMap<>(SoundMoment.class);
	private final Map<SoundMoment, SoundLayer>       pack   = new EnumMap<>(SoundMoment.class);
	private final double                             heardBlocks;
	private final double                             passBlocks;
	private final double                             explodeHeardBlocks;

	public SoundSheet(Map<SoundMoment, List<SoundLayer>> layers, Map<SoundMoment, SoundLayer> pack, double heardBlocks,
	                  double passBlocks, double explodeHeardBlocks) {
		layers.forEach((moment, list) -> this.layers.put(moment, List.copyOf(list)));
		this.pack.putAll(pack);
		this.heardBlocks        = heardBlocks;
		this.passBlocks         = passBlocks;
		this.explodeHeardBlocks = explodeHeardBlocks;
	}

	/** What a player without the resource pack hears. */
	public List<SoundLayer> layers(SoundMoment moment) {
		return layers.getOrDefault(moment, List.of());
	}

	/** What a player with the resource pack hears instead; {@code null}: the pack has nothing for this moment. */
	@Nullable
	public SoundLayer pack(SoundMoment moment) {
		return pack.get(moment);
	}

	/** How far a shot is heard. */
	public double getHeardBlocks() {
		return heardBlocks;
	}

	/** How close a bullet has to pass to be heard. */
	public double getPassBlocks() {
		return passBlocks;
	}

	public double getExplodeHeardBlocks() {
		return explodeHeardBlocks;
	}

}
