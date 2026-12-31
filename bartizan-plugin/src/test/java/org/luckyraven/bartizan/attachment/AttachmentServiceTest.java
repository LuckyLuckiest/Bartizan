package org.luckyraven.bartizan.attachment;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.reload.Reload;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.attachment.AttachmentService.Answer;
import org.luckyraven.bartizan.attachment.AttachmentService.PutOn;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("putting on and taking off never doubles or loses an attachment")
class AttachmentServiceTest {

	private static final int SLOT = 4;

	private final ItemStack[]     slots     = new ItemStack[36];
	private final Player          player    = mock(Player.class);
	private final PlayerInventory inventory = mock(PlayerInventory.class);

	@TempDir
	Path tempDir;

	private AttachmentFixture server;
	private AttachmentService service;

	@BeforeEach
	void setUp() throws Exception {
		server  = new AttachmentFixture(tempDir, "rifle", "awp", "knife");
		service = new AttachmentService(server.service, server.attachments);

		when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
		when(player.getInventory()).thenReturn(inventory);
		when(inventory.getStorageContents()).thenReturn(slots);
		when(inventory.getItem(anyInt())).thenAnswer(call -> slots[call.<Integer>getArgument(0)]);
		doAnswer(call -> slots[call.<Integer>getArgument(0)] = call.getArgument(1)).when(inventory).setItem(anyInt(), any());
		when(inventory.addItem(any())).thenAnswer(call -> add(call.getArgument(0)));
	}

	private Map<Integer, ItemStack> add(ItemStack item) {
		for (ItemStack slot : slots) {
			if (slot == null || !slot.isSimilar(item) || slot.getAmount() >= 64) continue;
			slot.setAmount(slot.getAmount() + 1);
			return new HashMap<>();
		}
		for (int i = 0; i < slots.length; i++) {
			if (slots[i] != null) continue;
			slots[i] = item;
			return new HashMap<>();
		}
		return new HashMap<>(Map.of(0, item));
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	@DisplayName("the gun has it, the cursor has one less, and the items given in stay as they were")
	void putOn() {
		ItemStack gun = server.gun("rifle"), grips = server.loose("grip");
		grips.setAmount(3);
		ItemStack gunBefore = gun.clone(), gripsBefore = grips.clone();

		PutOn done = service.putOn(player, gun, grips);

		assertEquals(Answer.DONE, done.answer());
		assertEquals(Map.of(AttachmentPlace.GRIP, "grip"), AttachmentTag.names(done.gun()));
		assertEquals(2, done.cursor().getAmount());
		assertEquals(gunBefore, gun);
		assertEquals(gripsBefore, grips);
		grips.setAmount(1);
		assertNull(service.putOn(player, gun, grips).cursor());
	}

	@Test
	@DisplayName("every refusal keeps both items")
	void refusals() throws Exception {
		ItemStack rifle = server.gun("rifle"), grip = server.loose("grip"), two = rifle.clone();
		two.setAmount(2);

		assertRefused(Answer.NOT_A_GUN, null, grip);
		assertRefused(Answer.NOT_A_GUN, server.gun("knife"), grip);
		assertRefused(Answer.NOT_A_GUN, two, grip);
		assertRefused(Answer.WRONG_GUN, server.gun("awp"), grip);
		assertRefused(Answer.WRONG_GUN, rifle, new ItemStack(Material.STICK));
		assertRefused(Answer.PLACE_TAKEN, server.with(server.gun("rifle"), "red_dot"), server.loose("long_scope"));

		reloading(server.live(rifle), true);
		assertRefused(Answer.RELOADING, rifle, grip);
		reloading(server.live(rifle), false);
		when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
		assertRefused(Answer.CREATIVE, rifle, grip);
	}

	private void assertRefused(Answer answer, ItemStack gun, ItemStack cursor) {
		PutOn refused = service.putOn(player, gun, cursor);
		assertEquals(answer, refused.answer());
		assertNull(refused.gun());
		assertNull(refused.cursor());
	}

	@Test
	@DisplayName("an aiming gun leaves its scope first, so the change counts at once")
	void aiming() {
		ItemStack gun = server.gun("rifle");
		server.live(gun).getScopeData().setScoped(true);

		PutOn done = service.putOn(player, gun, server.loose("grip"));

		GunWeapon live = server.live(done.gun());
		assertFalse(live.getScopeData().isScoped());
		assertEquals(((GunWeapon) server.guns.getWeapon("rifle")).getStats().get(GunStat.RECOIL) * 0.8,
		             live.getStats().get(GunStat.RECOIL), 1e-9);
	}

	@Test
	@DisplayName("taken off: the item is back once, the gun is plain, a second click finds nothing")
	void takeOff() {
		ItemStack plain = server.gun("rifle");
		slots[SLOT] = server.with(plain.clone(), "grip");
		UUID id = WeaponService.getWeaponUUID(plain);

		assertEquals(Answer.DONE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		assertTrue(slots[SLOT].isSimilar(plain));
		assertEquals(1, count(server.loose("grip")));

		assertEquals(Answer.NOT_THERE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		assertEquals(1, count(server.loose("grip")));
	}

	@Test
	@DisplayName("a full inventory: it stays on the gun, unless a stack of the same has room")
	void full() {
		Arrays.fill(slots, new ItemStack(Material.STONE, 64));
		ItemStack gun = server.with(server.gun("rifle"), "grip"), before = gun.clone();
		slots[SLOT] = gun;
		UUID id = WeaponService.getWeaponUUID(gun);

		assertEquals(Answer.NO_ROOM, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		assertEquals(before, slots[SLOT]);

		slots[9] = server.loose("grip");
		assertEquals(Answer.DONE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		assertEquals(2, slots[9].getAmount());
	}

	@Test
	@DisplayName("the gun moved away, another gun is there, creative, a missing file, a running reload")
	void takeOffRefusals() throws Exception {
		ItemStack gun = server.with(server.gun("rifle"), "grip");
		UUID      id  = WeaponService.getWeaponUUID(gun);

		assertEquals(Answer.NOT_THERE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		slots[SLOT] = server.with(server.gun("rifle"), "grip");
		assertEquals(Answer.NOT_THERE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		slots[SLOT] = gun;
		assertEquals(Answer.NOT_THERE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "gone"));
		reloading(server.live(gun), true);
		assertEquals(Answer.RELOADING, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		reloading(server.live(gun), false);
		when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
		assertEquals(Answer.CREATIVE, service.takeOff(player, SLOT, id, AttachmentPlace.GRIP, "grip"));
		assertEquals(0, count(server.loose("grip")));
	}

	@Test
	@DisplayName("two copies of one gun: only the clicked one changes")
	void twoCopies() {
		ItemStack gun = server.with(server.gun("rifle"), "grip");
		slots[SLOT]     = gun.clone();
		slots[SLOT + 1] = gun.clone();

		service.takeOff(player, SLOT, WeaponService.getWeaponUUID(gun), AttachmentPlace.GRIP, "grip");

		assertTrue(AttachmentTag.names(slots[SLOT]).isEmpty());
		assertEquals(gun, slots[SLOT + 1]);
	}

	@Test
	@DisplayName("for other plugins: the loose items, and a new gun without one; the gun given in stays")
	void forOtherPlugins() throws Exception {
		ItemStack       gun   = server.with(server.gun("rifle"), "grip", "compensator"), before = gun.clone();
		List<ItemStack> loose = new ArrayList<>(service.looseItems(gun));

		assertEquals(List.of("compensator", "grip"), loose.stream().map(AttachmentTag::nameOf).toList());
		assertEquals(Map.of(AttachmentPlace.MUZZLE, "compensator"), AttachmentTag.names(service.without(gun, "grip")));
		assertNull(service.without(gun, "red_dot"));
		assertEquals(before, gun);

		Files.delete(tempDir.resolve("attachment/grip.yml"));
		server.attachments.load();
		assertNull(service.without(gun, "grip"), "there is no item to give back");
	}

	private int count(ItemStack like) {
		return Arrays.stream(slots).filter(slot -> slot != null && slot.isSimilar(like)).mapToInt(ItemStack::getAmount).sum();
	}

	private static void reloading(GunWeapon gun, boolean on) throws Exception {
		Reload reload = mock(Reload.class);
		when(reload.isReloading()).thenReturn(on);
		for (Class<?> type = gun.getClass(); type != null; type = type.getSuperclass()) {
			for (Field field : type.getDeclaredFields()) {
				if (field.getType() != Reload.class) continue;
				field.setAccessible(true);
				field.set(gun, reload);
				return;
			}
		}
		throw new IllegalStateException("no reload in " + gun);
	}

}
