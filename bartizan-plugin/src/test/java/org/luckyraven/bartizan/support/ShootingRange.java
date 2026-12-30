package org.luckyraven.bartizan.support;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * A mock {@link World} with real box geometry: its two scans answer as {@code CraftWorld} does - the nearest box the
 * ray meets, entity boxes grown by the ray size, the filter asked first, and the far side of a box the ray starts in.
 * The shooter stands at x=0, z=0 and looks along +X.
 */
public final class ShootingRange {

	public static final double EYE_HEIGHT = 1.62;

	private final World                    world    = mock(World.class);
	private final Map<Entity, BoundingBox> entities = new LinkedHashMap<>();
	private final Map<Block, BoundingBox>  blocks   = new LinkedHashMap<>();

	public ShootingRange() {
		lenient().when(world.rayTraceEntities(any(Location.class), any(Vector.class), anyDouble(), anyDouble(), any()))
		         .thenAnswer(invocation -> {
			         Predicate<Entity> filter = invocation.getArgument(4);
			         return nearest(entities, invocation.getArgument(0), invocation.getArgument(1),
			                        invocation.getArgument(2), invocation.getArgument(3), filter);
		         });
		lenient().when(world.rayTraceBlocks(any(Location.class), any(Vector.class), anyDouble(),
		                                    any(FluidCollisionMode.class), anyBoolean()))
		         .thenAnswer(invocation -> nearest(blocks, invocation.getArgument(0), invocation.getArgument(1),
		                                           invocation.getArgument(2), 0.0, block -> true));
	}

	private static <T> RayTraceResult nearest(Map<T, BoundingBox> boxes, Location from, Vector dir, double distance,
	                                          double raySize, Predicate<T> filter) {
		RayTraceResult nearest = null;
		double         best    = Double.MAX_VALUE;
		for (Map.Entry<T, BoundingBox> entry : boxes.entrySet()) {
			if (!filter.test(entry.getKey())) continue;

			RayTraceResult hit = entry.getValue().clone().expand(raySize).rayTrace(from.toVector(), dir, distance);
			if (hit == null) continue;

			double hitDistance = hit.getHitPosition().distance(from.toVector());
			if (hitDistance >= best) continue;

			best    = hitDistance;
			nearest = entry.getKey() instanceof Block block
			          ? new RayTraceResult(hit.getHitPosition(), block, hit.getHitBlockFace())
			          : new RayTraceResult(hit.getHitPosition(), (Entity) entry.getKey(), hit.getHitBlockFace());
		}
		return nearest;
	}

	public World world() {
		return world;
	}

	public Player shooter() {
		Player shooter = person(Player.class, 0, 0);
		lenient().when(shooter.getEyeLocation())
		         .thenAnswer(invocation -> new Location(world, 0, EYE_HEIGHT, 0, -90F, 0F));
		return shooter;
	}

	/**
	 * Somebody 0.6 wide and 1.8 high with 100 health and the feet at {@code x, 0, z}. Health, fire and the invulnerable
	 * flag keep their state, and {@code damage} does nothing while the flag is on, as in the game.
	 */
	public <T extends LivingEntity> T person(Class<T> type, double x, double z) {
		T           person = mock(type);
		BoundingBox box    = new BoundingBox(x - 0.3, 0, z - 0.3, x + 0.3, 1.8, z + 0.3);
		entities.put(person, box);

		double[]  health       = {100.0};
		int[]     fire         = {-20};
		boolean[] invulnerable = {false};
		UUID      uuid         = UUID.randomUUID();
		int       id           = entities.size();

		lenient().when(person.getUniqueId()).thenReturn(uuid);
		lenient().when(person.getEntityId()).thenReturn(id);
		lenient().when(person.getWorld()).thenReturn(world);
		lenient().when(person.getLocation()).thenAnswer(invocation -> new Location(world, x, 0, z));
		lenient().when(person.getBoundingBox()).thenAnswer(invocation -> box.clone());
		lenient().when(person.getVelocity()).thenAnswer(invocation -> new Vector());
		lenient().when(person.isOnGround()).thenReturn(true);
		lenient().when(person.isValid()).thenReturn(true);
		lenient().when(person.getHealth()).thenAnswer(invocation -> health[0]);
		lenient().when(person.getFireTicks()).thenAnswer(invocation -> fire[0]);
		lenient().when(person.isInvulnerable()).thenAnswer(invocation -> invulnerable[0]);
		doAnswer(invocation -> {
			if (!invulnerable[0]) health[0] -= invocation.<Double>getArgument(0);
			return null;
		}).when(person).damage(anyDouble(), any());
		doAnswer(invocation -> {
			fire[0] = invocation.getArgument(0);
			return null;
		}).when(person).setFireTicks(anyInt());
		doAnswer(invocation -> {
			invulnerable[0] = invocation.getArgument(0);
			return null;
		}).when(person).setInvulnerable(anyBoolean());
		return person;
	}

	/**
	 * A wall across the whole range from {@code fromX} to {@code toX}.
	 */
	public Block wall(Material material, double fromX, double toX) {
		return block(material, new BoundingBox(fromX, -50, -50, toX, 50, 50));
	}

	public Block block(Material material, BoundingBox box) {
		Block block = mock(Block.class);
		lenient().when(block.getType()).thenReturn(material);
		lenient().when(block.getBoundingBox()).thenAnswer(invocation -> box.clone());
		blocks.put(block, box);
		return block;
	}

}
