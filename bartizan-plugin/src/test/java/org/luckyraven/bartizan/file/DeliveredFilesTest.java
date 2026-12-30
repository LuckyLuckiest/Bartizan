package org.luckyraven.bartizan.file;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DeliveredFiles - shipped files update themselves, changed ones stay")
class DeliveredFilesTest {

	private static final String V1 = "Class: Rifle\nStats:\n   Damage: 3\n";
	private static final String V2 = "Class: Rifle\nStats:\n   Damage: 4\n   Range: 60\n";

	@TempDir
	Path folder;

	private final Map<String, String> jar = new HashMap<>(Map.of("weapon/rifle.yml", V1, "weapon/awp.yml", "a: 1\n"));

	private void start() {
		new DeliveredFiles(folder, jar::get).deliver("weapon", List.of("rifle.yml", "awp.yml"));
	}

	private Path file(String name) {
		return folder.resolve("weapon/" + name);
	}

	private String text(String name) throws IOException {
		return Files.readString(file(name));
	}

	@Test
	@DisplayName("a file nobody changed becomes the new one, also when an editor changed the line ends")
	void untouched_isReplaced() throws IOException {
		start();
		assertEquals(V1, text("rifle.yml"));

		Files.writeString(file("rifle.yml"), V1.replace("\n", "\r\n"));
		jar.put("weapon/rifle.yml", V2);
		start();
		assertEquals(V2, text("rifle.yml"));
		assertFalse(Files.exists(file("rifle.yml.new")));
	}

	@Test
	@DisplayName("a changed file stays, the new one lies beside it until both are the same")
	void changed_stays() throws IOException {
		start();
		String mine = V1.replace("3", "9");
		Files.writeString(file("rifle.yml"), mine);
		start();
		assertFalse(Files.exists(file("rifle.yml.new")), "there is nothing new yet");

		jar.put("weapon/rifle.yml", V2);
		start();
		assertEquals(mine, text("rifle.yml"));
		assertEquals(V2, text("rifle.yml.new"));
		assertEquals("Stats.Damage: yours 9, new 4; Stats.Range: yours not set, new 60",
		             DeliveredFiles.differences(mine, V2));

		start();
		assertEquals(mine, text("rifle.yml"), "and it stays at every later start");

		Files.writeString(file("rifle.yml"), V2);
		start();
		assertFalse(Files.exists(file("rifle.yml.new")));
	}

	@Test
	@DisplayName("a deleted file stays deleted, a deleted folder comes back whole")
	void deleted() throws IOException {
		start();
		Files.delete(file("rifle.yml"));
		start();
		assertFalse(Files.exists(file("rifle.yml")));

		Files.delete(file("awp.yml"));
		start();
		assertEquals(V1, text("rifle.yml"));
		assertEquals("a: 1\n", text("awp.yml"));
	}

	@Test
	@DisplayName("a file of the old layout is kept as rifle-old.yml and the new one takes its place")
	void oldLayout_isRenamed() throws IOException {
		String gun = "Shoot:\n   Projectile:\n      Damage:\n         Base: 5\n", other = "Shoot:\n   Recoil:\n      Amount: 1\n";
		Files.createDirectories(folder.resolve("weapon"));
		Files.writeString(file("rifle.yml"), gun);
		Files.writeString(file("awp.yml"), other);
		Files.writeString(file("awp-old.yml"), "older");
		start();

		assertEquals(gun, text("rifle-old.yml"));
		assertEquals(V1, text("rifle.yml"));
		assertEquals(other, text("awp-old (1).yml"));
		assertEquals("older", text("awp-old.yml"));
		assertEquals("a: 1\n", text("awp.yml"));
	}

	@Test
	@DisplayName("a file an old editor saved with other letters is handled like every other")
	void otherCharacterSet() throws IOException {
		Files.createDirectories(folder.resolve("weapon"));
		Files.write(file("rifle.yml"), "Name: \u00fc\nShoot:\n   Recoil:\n      Amount: 1\n".getBytes(StandardCharsets.ISO_8859_1));
		start();

		assertEquals(V1, text("rifle.yml"));
		assertTrue(Files.exists(file("rifle-old.yml")));
	}

}
