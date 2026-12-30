package org.luckyraven.bartizan.api.weapon.recoil;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.support.WeaponFixtures;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.RecoilData;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.keystone.nms.PacketAdapter;
import org.luckyraven.keystone.nms.PacketBridge;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * {@code Recoil.Up} turns the view up by exactly that many degrees and {@code Side} to a random side. Until 0.7.5 every
 * shot also turned the view one degree to the right, whatever the file said (BZ-WM-21).
 */
@DisplayName("RecoilManager — the kick in degrees")
class RecoilManagerTest {

	private CapturingPacketAdapter adapter;
	private Player                 player;

	@BeforeEach
	void setUp() {
		adapter = new CapturingPacketAdapter();
		PacketBridge.install(adapter);
		player = mock(Player.class);
	}

	@AfterEach
	void tearDown() {
		PacketBridge.reset();
	}

	@Test
	@DisplayName("Up 0.45 turns the view up by 0.45 degrees and not to the side (BZ-WM-21)")
	void up_exactDegrees_noSideDrift() {
		manager(weapon(0.45, 0), 0.9).applyRecoil(player);

		assertRotation(0f, -0.45f);
	}

	@Test
	@DisplayName("Side goes both ways, at most the number in the file")
	void side_bothWays() {
		manager(weapon(1, 0.2), 0.0).applyRecoil(player);
		assertRotation(-0.2f, -1f);

		manager(weapon(1, 0.2), 0.75).applyRecoil(player);
		assertRotation(0.1f, -1f);
	}

	@Test
	@DisplayName("sneaking makes the kick 30 percent smaller")
	void sneaking_smaller() {
		when(player.isSneaking()).thenReturn(true);

		manager(weapon(2, 1), 0.0).applyRecoil(player);

		assertRotation(-0.7f, -1.4f);
	}

	@Test
	@DisplayName("no kick, no packet")
	void nothing_noPacket() {
		manager(weapon(0, 0), 0.5).applyRecoil(player);

		assertNull(adapter.lastViewer);
	}

	@Test
	@DisplayName("a gun whose RECOIL number is halved also kicks half as far to the side")
	void changedStat_scalesTheSide() {
		GunWeapon gun = spy(WeaponFixtures.gunWeapon(30, 1));
		gun.setRecoilData(new RecoilData(2, 1, 0, 0));
		doReturn(GunStats.of(Map.of(GunStat.RECOIL, 1.0))).when(gun).getStats();

		manager(gun, 0.0).applyRecoil(player);

		assertRotation(-0.5f, -1f);
	}

	private void assertRotation(float expectedYaw, float expectedPitch) {
		assertEquals(player, adapter.lastViewer);
		assertEquals(expectedYaw, adapter.lastDeltaYaw, 0.0001f);
		assertEquals(expectedPitch, adapter.lastDeltaPitch, 0.0001f);
	}

	private static Weapon weapon(double up, double side) {
		Weapon weapon = mock(Weapon.class);
		when(weapon.getRecoilData()).thenReturn(new RecoilData(up, side, 0, 0));
		return weapon;
	}

	/** A manager whose random number is always {@code roll}: 0 is fully left, 0.5 the middle. */
	private static RecoilManager manager(Weapon weapon, double roll) {
		return new RecoilManager(weapon, new Random() {
			@Override
			public double nextDouble() {
				return roll;
			}
		});
	}

	private static final class CapturingPacketAdapter implements PacketAdapter {

		private Player lastViewer;
		private float  lastDeltaYaw;
		private float  lastDeltaPitch;

		@Override
		public void relativeCameraRotation(Player viewer, float deltaYaw, float deltaPitch) {
			this.lastViewer     = viewer;
			this.lastDeltaYaw   = deltaYaw;
			this.lastDeltaPitch = deltaPitch;
		}

		@Override
		public void updateInventoryTitle(Player viewer, String legacyColored) {
		}

		@Override
		public void resendInventoryContents(Player viewer, Inventory inventory) {
		}

		@Override
		public void resendCarriedItem(Player viewer) {
		}

		@Override
		public int openFakeWindow(Player viewer, FakeWindowType type, String legacyColoredTitle) {
			return -1;
		}

		@Override
		public void setProperty(Player viewer, int windowId, int property, int value) {
		}
	}
}
