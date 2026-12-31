package org.luckyraven.bartizan.item;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.attachment.AttachmentFixture;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A gun with attachments is not a plain gun, and {@code attachment:grip} is an item text of its own. */
class AttachmentVocabularyTest {

	private final WeaponItemSerializer guns = new WeaponItemSerializer();

	@TempDir
	Path folder;

	private AttachmentFixture server;

	@BeforeEach
	void setUp() throws Exception {
		server = new AttachmentFixture(folder, "rifle");
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	void gunTextNamesItsAttachmentsInPlaceOrder() {
		assertEquals("rifle", guns.extract(server.gun("rifle")));
		assertEquals("rifle+compensator+grip", guns.extract(server.with(server.gun("rifle"), "grip", "compensator")));
	}

	@Test
	void attachmentWithoutFileStillMakesTheGunNotPlain() throws Exception {
		server.write("mine.yml", Files.readString(folder.resolve("attachment/grip.yml")));
		server.attachments.onInitialize(false);
		ItemStack gun = server.with(server.gun("rifle"), "mine");

		Files.delete(folder.resolve("attachment/mine.yml"));
		server.attachments.onInitialize(false);

		assertTrue(server.attachments.get("mine").isEmpty());
		assertEquals("rifle+mine", guns.extract(gun));
	}

	@Test
	void textOfAGunWithAttachmentsConvertsToNothing() {
		WeaponConverter converter = new WeaponConverter(server.service);

		assertNotNull(converter.convert("WEAPON", "rifle", Map.of()));
		assertNull(converter.convert("WEAPON", "rifle+grip", Map.of()));
	}

	@Test
	void attachmentTextRoundTrips() {
		AttachmentItemSerializer serializer = new AttachmentItemSerializer(server.attachments);
		AttachmentConverter      converter  = new AttachmentConverter(server.attachments);

		ItemStack grip = converter.convert("ATTACHMENT", "grip", Map.of());

		assertTrue(serializer.claims(grip));
		assertEquals("grip", serializer.extract(grip));
		assertEquals(BartizanItemKind.ATTACHMENT, serializer.kind());
		assertNull(converter.convert("ATTACHMENT", "nothing", Map.of()));
		assertNull(converter.convert("ATTACHMENT", null, Map.of()));
		assertFalse(serializer.claims(server.gun("rifle")));
		assertFalse(serializer.claims(server.with(server.gun("rifle"), "grip")));
	}

}
