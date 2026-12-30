package org.luckyraven.bartizan.api.weapon.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.luckyraven.keystone.exception.PluginException;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DurabilityData implements Cloneable {

	private short onShot;
	/** Ticks after the first shot until the weapon is used up, -1 = never. */
	private int   consumeOnTime = -1;

	@Override
	public DurabilityData clone() {
		try {
			return (DurabilityData) super.clone();
		} catch (CloneNotSupportedException exception) {
			throw new PluginException(exception);
		}
	}

}
