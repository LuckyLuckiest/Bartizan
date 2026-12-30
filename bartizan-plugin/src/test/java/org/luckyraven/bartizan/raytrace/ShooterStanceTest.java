package org.luckyraven.bartizan.raytrace;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.stats.GunClass;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("ShooterStance - computer players")
class ShooterStanceTest {

	@Test
	@DisplayName("an NPC stands with every gun, but aims with a sniper rifle, else it hits nothing")
	void npc_aimsOnlyWithASniperRifle() {
		Player npc = mock(Player.class);
		when(npc.hasMetadata("NPC")).thenReturn(true);

		for (LivingEntity shooter : new LivingEntity[]{npc, mock(LivingEntity.class)}) {
			for (GunClass gunClass : GunClass.values()) {
				GunWeapon gun = mock(GunWeapon.class);
				when(gun.getGunClass()).thenReturn(gunClass);
				assertEquals(gunClass == GunClass.SNIPER ? 1.0 : 0.0, ShooterStance.of(shooter, gun).aimed(), gunClass.name());
			}
		}
	}

}
