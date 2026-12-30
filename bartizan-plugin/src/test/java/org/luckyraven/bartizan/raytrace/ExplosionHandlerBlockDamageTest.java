package org.luckyraven.bartizan.raytrace;

import java.util.List;
import java.util.ArrayList;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.TileState;
import org.bukkit.block.BlockState;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.ExplosionData;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.keystone.util.ParticleUtil;
import org.mockito.MockedStatic;

import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BZ-RT-01: a {@code Block_Damage} explosion must hand its shooter to {@link BlockDamageManager}, so the break fires
 * a {@code WeaponBlockBreakEvent} a protection plugin can veto. {@code BlockDamageManagerTest} only covers the
 * manager itself.
 */
@DisplayName("ExplosionHandler.explode - block damage carries the shooter")
class ExplosionHandlerBlockDamageTest {

	@BeforeAll
	static void bootstrapBukkitRegistry() {
		// Material#isAir resolves through Registry on the test API - see the fixture javadoc
		BukkitRegistryFixture.install();
	}

	@Test
	@DisplayName("a Block_Damage blast passes the player shooter to every block it breaks")
	void blockDamage_passesPlayerShooter() {
		BlockDamageManager blockDamageManager = mock(BlockDamageManager.class);
		ExplosionHandler   handler            = new ExplosionHandler(mock(JavaPlugin.class),
		                                                             mock(WeaponRaytracer.class), blockDamageManager,
		                                                             mock(EffectRunner.class));

		World world = mock(World.class);
		Block stone = mock(Block.class);
		when(stone.getType()).thenReturn(Material.STONE);
		when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(stone);

		ExplosionData data = new ExplosionData();
		data.setRadius(1);
		data.setDamage(10);
		data.setBlockDamage(true);

		Player shooter = mock(Player.class);

		try (MockedStatic<ParticleUtil> particles = mockStatic(ParticleUtil.class)) {
			handler.explode(mock(Weapon.class), data, new Location(world, 0, 64, 0), shooter, 0);
		}

		verify(blockDamageManager, atLeastOnce()).breakByBlast(eq(stone), eq(shooter), anyInt(), any());
		verify(blockDamageManager, never()).breakByBlast(any(), isNull(), anyInt(), any());
	}

	private static Block block(Material type, BlockData data, BlockState state) {
		Block block = mock(Block.class);
		when(block.getType()).thenReturn(type);
		when(block.getBlockData()).thenReturn(data);
		when(block.getState()).thenReturn(state);
		return block;
	}

	@Test
	@DisplayName("BZ-RT-28, BZ-RT-33: only whole, plain blocks break")
	void isBreakable_onlyPlainBlocks() {
		BlockState plain = mock(BlockState.class);

		assertTrue(ExplosionHandler.isBreakable(block(Material.STONE, mock(BlockData.class), plain)));
		assertTrue(ExplosionHandler.isBreakable(block(Material.OAK_STAIRS, mock(Stairs.class), plain)));

		assertFalse(ExplosionHandler.isBreakable(block(Material.CHEST, mock(BlockData.class), mock(TileState.class))));
		assertFalse(ExplosionHandler.isBreakable(block(Material.FIRE, mock(BlockData.class), plain)),
		            "it would come back as a flame nothing puts out");
		assertFalse(ExplosionHandler.isBreakable(block(Material.OAK_DOOR, mock(Door.class), plain)));
		assertFalse(ExplosionHandler.isBreakable(block(Material.SUNFLOWER, mock(Bisected.class), plain)));
		assertFalse(ExplosionHandler.isBreakable(block(Material.OBSIDIAN, mock(BlockData.class), plain)));
		assertFalse(ExplosionHandler.isBreakable(block(Material.BEDROCK, mock(BlockData.class), plain)));
	}

	@Test
	@DisplayName("BZ-RT-29: a blast with too many blocks leaves a smaller hole, not a half one; Block_Radius is its own")
	void blockDamage_nearestFirst_ownRadius() {
		BlockDamageManager manager = mock(BlockDamageManager.class);
		when(manager.breakByBlast(any(), any(), anyInt(), any())).thenReturn(true);
		ExplosionHandler handler = new ExplosionHandler(mock(JavaPlugin.class), mock(WeaponRaytracer.class), manager,
		                                                mock(EffectRunner.class));
		World        world  = mock(World.class);
		List<Double> broken = new ArrayList<>();
		when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
			int x = call.getArgument(0), y = call.<Integer>getArgument(1) - 64, z = call.getArgument(2);
			broken.add(Math.sqrt(x * x + y * y + z * z));
			Block stone = block(Material.STONE, mock(BlockData.class), mock(BlockState.class));
			when(stone.getLocation()).thenReturn(new Location(world, x, y, z));
			return stone;
		});

		ExplosionData data = new ExplosionData();
		data.setRadius(1);
		data.setDamage(1);
		data.setBlockDamage(true);
		data.setBlockRadius(7);
		data.setBlockRestoreTicks(600);
		try (MockedStatic<ParticleUtil> particles = mockStatic(ParticleUtil.class)) {
			handler.explode(mock(Weapon.class), data, new Location(world, 0, 64, 0), null, 0);
		}

		verify(manager, times(512)).breakByBlast(any(), isNull(), eq(600), any());
		assertEquals(512, broken.size());
		for (int i = 1; i < broken.size(); i++) assertTrue(broken.get(i) >= broken.get(i - 1));
	}

}
