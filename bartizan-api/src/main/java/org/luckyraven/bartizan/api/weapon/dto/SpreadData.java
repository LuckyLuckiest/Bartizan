package org.luckyraven.bartizan.api.weapon.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.luckyraven.keystone.exception.PluginException;

/**
 * {@code Stats.Spread} of a gun, in degrees off the crosshair. {@link #standing}, {@link #sneaking} and {@link #aiming}
 * are where the circle starts, {@link #walking} and {@link #jumping} come on top, and every shot adds
 * {@link #perShot} up to {@link #maximum} until {@link #recovery} seconds without a shot.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SpreadData implements Cloneable {

	private double standing;
	private double sneaking;
	private double aiming;
	private double walking;
	private double jumping;
	private double perShot;
	private double maximum;
	private double recovery;

	@Override
	public SpreadData clone() {
		try {
			return (SpreadData) super.clone();
		} catch (CloneNotSupportedException exception) {
			throw new PluginException(exception);
		}
	}

}
