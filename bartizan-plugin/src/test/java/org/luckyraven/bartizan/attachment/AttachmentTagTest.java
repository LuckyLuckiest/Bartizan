package org.luckyraven.bartizan.attachment;

import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("attachments in the data of the gun item")
class AttachmentTagTest {

	private static final NamespacedKey MARK = NamespacedKey.fromString("other:mark");

	@TempDir
	Path tempDir;

	private AttachmentFixture server;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(tempDir, "rifle", "awp");
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	@DisplayName("put on and taken off again, it is the same item, and the gun is a plain gun")
	void thereAndBack() {
		ItemStack plain = server.gun("rifle"), gun = plain.clone();

		server.with(gun, "grip");
		assertEquals(Map.of(AttachmentPlace.GRIP, "grip"), AttachmentTag.names(gun));
		assertFalse(gun.isSimilar(plain));

		ItemStack back = AttachmentTag.peek(gun, AttachmentPlace.GRIP, server.attachments.get("grip").orElseThrow());
		assertTrue(back.isSimilar(server.loose("grip")), back + " is not " + server.loose("grip"));

		AttachmentTag.remove(gun, AttachmentPlace.GRIP);
		server.service.syncItem(gun, null);
		assertTrue(gun.isSimilar(plain), gun + " is not " + plain);
	}

	@Test
	@DisplayName("tags of every type and lines of other plugins come back, once")
	void foreignThings() {
		ItemStack grip = server.loose("grip");
		change(grip, meta -> {
			PersistentDataContainer data = meta.getPersistentDataContainer();
			data.set(MARK, PersistentDataType.STRING, "dealer");
			data.set(NamespacedKey.fromString("other:int"), PersistentDataType.INTEGER, 7);
			data.set(NamespacedKey.fromString("other:long"), PersistentDataType.LONG, 8L);
			data.set(NamespacedKey.fromString("other:bytes"), PersistentDataType.BYTE_ARRAY, new byte[] {1, 2});
			PersistentDataContainer inner = data.getAdapterContext().newPersistentDataContainer();
			inner.set(MARK, PersistentDataType.STRING, "deep");
			data.set(NamespacedKey.fromString("other:box"), PersistentDataType.TAG_CONTAINER, inner);
			List<String> lore = new ArrayList<>(meta.getLore());
			lore.add(ChatColor.RED + "Stolen");
			meta.setLore(lore);
		});

		ItemStack gun = server.gun("rifle");
		AttachmentTag.put(gun, AttachmentPlace.GRIP, grip);
		ItemStack back = AttachmentTag.peek(gun, AttachmentPlace.GRIP, server.attachments.get("grip").orElseThrow());

		assertTrue(back.isSimilar(grip), back + " is not " + grip);
		PersistentDataContainer data = back.getItemMeta().getPersistentDataContainer();
		assertArrayEquals(new byte[] {1, 2}, data.get(NamespacedKey.fromString("other:bytes"), PersistentDataType.BYTE_ARRAY));
		assertEquals("deep", data.get(NamespacedKey.fromString("other:box"), PersistentDataType.TAG_CONTAINER)
		                         .get(MARK, PersistentDataType.STRING));
	}

	@Test
	@DisplayName("a name from the anvil comes back, a new name in the file does not count as one")
	void anvilName() {
		ItemStack grip = server.loose("grip"), gun = server.gun("rifle");
		change(grip, meta -> meta.setDisplayName("Bob's Grip"));
		AttachmentTag.put(gun, AttachmentPlace.GRIP, grip);
		Attachment old = server.attachments.get("grip").orElseThrow();
		assertTrue(AttachmentTag.peek(gun, AttachmentPlace.GRIP, old).isSimilar(grip));

		ItemStack other = server.gun("rifle");
		AttachmentTag.put(other, AttachmentPlace.GRIP, server.loose("grip"));
		Attachment today = new Attachment(old.name(), old.place(), old.fits(), old.material(), "Handle", old.lore(), "",
		                                  0, 0, old.changes(), null);
		assertTrue(AttachmentTag.peek(other, AttachmentPlace.GRIP, today).isSimilar(today.buildItem()));
	}

	@Test
	@DisplayName("a changed file text does not double the lines or lose the foreign one")
	void changedText() throws Exception {
		ItemStack grip = server.loose("grip");
		change(grip, meta -> {
			List<String> lore = new ArrayList<>(meta.getLore());
			lore.add("Stolen");
			meta.setLore(lore);
		});
		ItemStack gun = server.gun("rifle");
		AttachmentTag.put(gun, AttachmentPlace.GRIP, grip);

		Attachment old   = server.attachments.get("grip").orElseThrow();
		Attachment today = new Attachment(old.name(), old.place(), old.fits(), old.material(), old.displayName(),
		                                  List.of("new text"), "", 0, 0, old.changes(), null);

		assertEquals(List.of("new text", "Stolen"),
		             AttachmentTag.peek(gun, AttachmentPlace.GRIP, today).getItemMeta().getLore());
	}

	@Test
	@DisplayName("a mark tag and a mark line on the gun survive put on, taken off and every use")
	void gunKeepsForeignThings() {
		ItemStack gun = server.gun("rifle");
		change(gun, meta -> {
			meta.getPersistentDataContainer().set(MARK, PersistentDataType.STRING, "dealer");
			List<String> lore = new ArrayList<>(meta.getLore());
			lore.add("Stolen");
			meta.setLore(lore);
		});

		server.with(gun, "grip", "red_dot");
		assertMarked(gun);
		AttachmentTag.remove(gun, AttachmentPlace.GRIP);
		server.service.syncItem(gun, null);

		assertMarked(gun);
		assertEquals(Map.of(AttachmentPlace.SIGHT, "red_dot"), AttachmentTag.names(gun));
	}

	private static void assertMarked(ItemStack gun) {
		assertEquals("dealer", gun.getItemMeta().getPersistentDataContainer().get(MARK, PersistentDataType.STRING));
		assertEquals(1, gun.getItemMeta().getLore().stream().filter("Stolen"::equals).count());
	}

	@Test
	@DisplayName("other items have no attachment name, and asking them changes nothing")
	void otherItems() {
		assertNull(AttachmentTag.nameOf(null));
		assertNull(AttachmentTag.nameOf(server.gun("rifle")));
		assertEquals("grip", AttachmentTag.nameOf(server.loose("grip")));
		assertEquals(Map.of(), AttachmentTag.names(server.loose("grip")));
		assertNull(AttachmentTag.peek(server.gun("rifle"), AttachmentPlace.GRIP,
		                              server.attachments.get("grip").orElseThrow()));
	}

	private static void change(ItemStack item, Consumer<ItemMeta> change) {
		ItemMeta meta = item.getItemMeta();
		change.accept(meta);
		item.setItemMeta(meta);
	}

}
