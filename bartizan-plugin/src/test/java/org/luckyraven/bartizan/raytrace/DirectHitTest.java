package org.luckyraven.bartizan.raytrace;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("DirectHit - one hit, asked first")
class DirectHitTest {

	private static Player victim(double before, double after) {
		Player victim = mock(Player.class);
		when(victim.isValid()).thenReturn(true);
		when(victim.getHealth()).thenReturn(before, after);
		when(victim.getNoDamageTicks()).thenReturn(7);
		when(victim.getVelocity()).thenReturn(new Vector(0.1, 0, 0));
		return victim;
	}

	@Test
	@DisplayName("a hit that landed says so; a refused one gives the hit protection back")
	void deal_landedOrRefused() {
		LivingEntity attacker = mock(LivingEntity.class);

		Player hurt = victim(20, 6);
		assertTrue(DirectHit.deal(hurt, 14, attacker, "tomahawk"));
		verify(hurt).damage(14, attacker);
		verify(hurt, never()).setNoDamageTicks(7);

		Player safe = victim(20, 20);
		assertFalse(DirectHit.deal(safe, 14, attacker, "tomahawk"));
		verify(safe).setNoDamageTicks(7);
	}

	@Test
	@DisplayName("asking neither pushes nor protects from the next hit, and nobody asks for themselves")
	void ask_leavesNoTrace() {
		Player victim = victim(20, 19.999);
		assertTrue(DirectHit.ask(victim, mock(LivingEntity.class), "flashbang"));
		verify(victim).setNoDamageTicks(7);
		verify(victim).setVelocity(new Vector(0.1, 0, 0));

		Player thrower = victim(20, 20);
		assertTrue(DirectHit.ask(thrower, thrower, "flashbang"));
		verify(thrower, never()).damage(anyDouble(), any());

		Player refused = victim(20, 20);
		assertFalse(DirectHit.ask(refused, mock(LivingEntity.class), "flashbang"));
		verify(refused, never()).setVelocity(any());
	}

	@Test
	@DisplayName("creative, spectator and god mode are untouchable")
	void isUntouchable_modesAndGod() {
		try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
			bukkit.when(Bukkit::getServicesManager).thenReturn(mock(ServicesManager.class));

			for (GameMode mode : GameMode.values()) {
				Player player = mock(Player.class);
				when(player.getGameMode()).thenReturn(mode);
				boolean expected = mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR;
				assertTrue(expected == DirectHit.isUntouchable(player), mode.name());
			}
			Player god = mock(Player.class);
			when(god.getGameMode()).thenReturn(GameMode.SURVIVAL);
			when(god.isInvulnerable()).thenReturn(true);
			WeaponRaytracerImplInvulnerabilityTest.withNpcCheck(false, () -> assertTrue(DirectHit.isUntouchable(god)));
		}
	}

	@Test
	@DisplayName("BZ-RT-34: god mode stops every weapon before the game is asked, an NPC's flag does not")
	void deal_godMode() {
		Player god = victim(20, 6);
		when(god.isInvulnerable()).thenReturn(true);

		WeaponRaytracerImplInvulnerabilityTest.withNpcCheck(false, () ->
				assertFalse(DirectHit.deal(god, 14, mock(LivingEntity.class), "tomahawk")));
		verify(god, never()).damage(anyDouble(), any());

		LivingEntity zombie = mock(LivingEntity.class);
		when(zombie.isInvulnerable()).thenReturn(true);
		assertFalse(DirectHit.isInGodMode(zombie));
	}

	@Test
	@DisplayName("an NPC still flagged from its spawn is hit like with a gun, and keeps the flag")
	void deal_flaggedNpc() {
		LivingEntity cop = mock(LivingEntity.class);
		boolean[]    flag = {true};
		double[]     health = {20};
		when(cop.isValid()).thenReturn(true);
		when(cop.isInvulnerable()).thenAnswer(call -> flag[0]);
		org.mockito.Mockito.doAnswer(call -> flag[0] = call.getArgument(0)).when(cop).setInvulnerable(org.mockito.ArgumentMatchers.anyBoolean());
		when(cop.getHealth()).thenAnswer(call -> health[0]);
		org.mockito.Mockito.doAnswer(call -> flag[0] ? null : (health[0] -= 14)).when(cop).damage(anyDouble(), any());

		assertFalse(DirectHit.isUntouchable(cop));
		assertTrue(DirectHit.deal(cop, 14, mock(LivingEntity.class), "tomahawk"));
		assertTrue(flag[0]);
	}

}
