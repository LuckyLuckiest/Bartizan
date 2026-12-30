package org.luckyraven.bartizan.api.weapon.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.luckyraven.keystone.exception.PluginException;

/** The {@code Recoil} of a weapon: what the view does with every shot, and how the shooter is pushed. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecoilData implements Cloneable {

	/** Degrees the view goes up. */
	private double up;
	/** The view goes at most this many degrees left or right. */
	private double side;
	private double pushVelocity;
	private double pushPowerUp;

	@Override
	public RecoilData clone() {
		try {
			return (RecoilData) super.clone();
		} catch (CloneNotSupportedException exception) {
			throw new PluginException(exception);
		}
	}

}
