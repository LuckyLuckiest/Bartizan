package org.luckyraven.bartizan.raytrace;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

@DisplayName("AreaVisuals")
class AreaVisualsTest {

	/** Campfire puffs alone fade before they cover anybody: seen in the game, two people plainly visible (BZ-FA-28). */
	@Test
	@DisplayName("smoke holds large dust that does not fade, sent to everybody far away too")
	void smoke_isOpaque() {
		World world = mock(World.class);

		AreaVisuals.smoke(new Location(world, 0, 64, 0), 4, 1);

		assertTrue(mockingDetails(world).getInvocations().stream().anyMatch(call -> {
			Object[] args = call.getArguments();
			return call.getMethod().getName().equals("spawnParticle") && args.length == 9 && (int) args[2] >= 40 &&
			       args[7] instanceof Particle.DustOptions dust && dust.getSize() == 4F && Boolean.TRUE.equals(args[8]);
		}));
	}

}
