package org.luckyraven.bartizan.attachment;

import org.bukkit.ChatColor;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.api.attachment.GunAttachments;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.SkinState;
import org.luckyraven.bartizan.api.weapon.stats.GunStat;
import org.luckyraven.bartizan.api.weapon.stats.GunStats;
import org.luckyraven.bartizan.weapon.WeaponManager;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("attachments change the numbers of one gun, once, always from its file")
class AttachmentApplierTest {

	@TempDir
	Path tempDir;

	private AttachmentFixture server;
	private GunWeapon         template;

	@BeforeEach
	void setUp() throws Exception {
		server   = new AttachmentFixture(tempDir, "rifle", "awp", "shotgun");
		template = (GunWeapon) server.guns.getWeapon("rifle");
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	@DisplayName("grip 0.8, compensator 0.7, both 0.56, red dot 0.8 on the spread")
	void numbers() {
		double kick = template.getStats().get(GunStat.RECOIL);

		assertEquals(kick * 0.8, recoil(server.with(server.gun("rifle"), "grip")), 1e-9);
		assertEquals(kick * 0.7, recoil(server.with(server.gun("rifle"), "compensator")), 1e-9);
		assertEquals(kick * 0.56, recoil(server.with(server.gun("rifle"), "compensator", "grip")), 1e-9);
		assertEquals(0.8, server.live(server.with(server.gun("rifle"), "red_dot")).getStats().get(GunStat.SPREAD), 1e-9);
		assertEquals(kick, template.getStats().get(GunStat.RECOIL), "the file never changes");
		assertEquals(kick, recoil(server.gun("rifle")), "nor another gun");
		assertSame(GunAttachments.NONE, template.getAttachments());
	}

	@Test
	@DisplayName("a scope changes the zoom and the night vision of this gun, and gives them back")
	void scopes() {
		ItemStack gun = server.with(server.gun("rifle"), "long_scope");
		assertEquals(template.getScopeData().getLevel() + 1, server.live(gun).getScopeData().getLevel());

		gun = server.with(gun, "night_scope");
		assertEquals(template.getScopeData().getLevel(), server.live(gun).getScopeData().getLevel());
		assertTrue(server.live(gun).getScopeData().isNightVision());

		AttachmentTag.remove(gun, AttachmentPlace.SIGHT);
		assertFalse(server.live(gun).getScopeData().isNightVision());
		assertFalse(template.getScopeData().isNightVision());
	}

	@Test
	@DisplayName("a changed aim time also counts for the wait after drawing the gun")
	void drawTime() throws Exception {
		server.write("stock.yml", """
				Information:
				   Material: SHULKER_SHELL
				Place: grip
				Fits:
				   - rifle
				Changes:
				   Aim_Time:
				      Set: 3
				""");
		server.attachments.load();
		int       before = template.getHandlingData().getEquipDelay();
		ItemStack gun    = server.with(server.gun("rifle"), "stock");

		assertEquals(60, server.live(gun).getHandlingData().getEquipDelay());
		AttachmentTag.remove(gun, AttachmentPlace.GRIP);
		assertEquals(before, server.live(gun).getHandlingData().getEquipDelay());
		assertEquals(before, template.getHandlingData().getEquipDelay());
	}

	@Test
	@DisplayName("a hundred uses: the numbers stay and nothing is worked out again")
	void hundredUses() {
		ItemStack gun   = server.with(server.gun("rifle"), "grip");
		GunStats  stats = server.live(gun).getStats();

		for (int i = 0; i < 100; i++) assertSame(stats, server.live(gun).getStats());
	}

	@Test
	@DisplayName("while the gun aims or reloads the change waits, then it comes")
	void waits() {
		ItemStack gun  = server.gun("rifle");
		GunWeapon live = server.live(gun);
		double    kick = live.getStats().get(GunStat.RECOIL);

		live.getScopeData().setScoped(true);
		AttachmentTag.put(gun, AttachmentPlace.GRIP, server.loose("grip"));
		assertEquals(kick, recoil(gun));
		live.getScopeData().setScoped(false);
		assertEquals(kick * 0.8, recoil(gun), 1e-9);
	}

	@Test
	@DisplayName("two copies of one gun in creative: each item decides for itself")
	void twoCopiesOneId() {
		ItemStack plain = server.gun("rifle"), withGrip = server.with(plain.clone(), "grip");
		double    kick  = template.getStats().get(GunStat.RECOIL);

		assertSame(server.live(plain), server.live(withGrip));
		assertEquals(kick * 0.8, recoil(withGrip), 1e-9);
		assertEquals(kick, recoil(plain), 1e-9);
		server.service.syncItem(plain, null);
		assertTrue(AttachmentTag.names(plain).isEmpty());
		assertEquals(kick * 0.8, recoil(withGrip), 1e-9);
	}

	@Test
	@DisplayName("a missing or unfitting attachment stays on the gun, does nothing, and works again with its file")
	void missingFile() throws Exception {
		ItemStack gun  = server.with(server.gun("rifle"), "grip");
		double    kick = template.getStats().get(GunStat.RECOIL);
		String    file = Files.readString(tempDir.resolve("attachment/grip.yml"));

		Files.delete(tempDir.resolve("attachment/grip.yml"));
		assertEquals(kick, recoil(afterReload(gun)), 1e-9);
		assertEquals(List.of("grip"), server.live(gun).getAttachments().names());

		server.write("grip.yml", file);
		assertEquals(kick * 0.8, recoil(afterReload(gun)), 1e-9);

		ItemStack awp = server.gun("awp");
		AttachmentTag.put(awp, AttachmentPlace.GRIP, server.loose("grip"));
		assertEquals(((GunWeapon) server.guns.getWeapon("awp")).getStats().get(GunStat.RECOIL), recoil(awp), 1e-9);
	}

	private ItemStack afterReload(ItemStack gun) {
		server.service.clear();
		server.attachments.onInitialize(false);
		return gun;
	}

	@Test
	@DisplayName("a restart gives the same numbers from the item alone")
	void restart() {
		ItemStack     gun   = server.with(server.gun("rifle"), "grip", "compensator");
		WeaponService fresh = new WeaponManager(server.guns, server.attachments);

		assertEquals(recoil(gun), ((GunWeapon) fresh.validateAndGetWeapon(null, gun)).getStats().get(GunStat.RECOIL));
		assertEquals(recoil(gun), ((GunWeapon) new WeaponManager(server.guns, server.attachments).peekWeapon(gun))
				.getStats().get(GunStat.RECOIL));
	}

	@Test
	@DisplayName("the lines stand under the magazine, change the Control bar and go away again")
	void lines() {
		ItemStack    gun    = server.gun("rifle");
		List<String> before = lore(gun);

		server.with(gun, "grip", "compensator");
		List<String> after = lore(gun);
		assertEquals(before.size() + 2, after.size());
		assertEquals(List.of("Compensator: kicks 30% less", "Grip: kicks 20% less"),
		             after.subList(after.size() - 2, after.size()));
		assertTrue(after.stream().anyMatch(line -> line.endsWith("Control 77")), after.toString());

		GunWeapon live = server.live(gun);
		live.setCurrentSelectiveFire(SelectiveFire.SINGLE);
		server.service.syncItem(gun, null);
		assertEquals(after.size(), lore(gun).size(), "another fire mode does not write them twice");

		AttachmentTag.remove(gun, AttachmentPlace.GRIP);
		AttachmentTag.remove(gun, AttachmentPlace.MUZZLE);
		server.service.syncItem(gun, null);
		assertEquals(before, lore(gun));
	}

	@Test
	@DisplayName("the look of an attachment wins over the look of the gun")
	void look() {
		GunWeapon gun = template.clone();
		gun.setAttachments(new GunAttachments(List.of("grip"), List.of(), 7));

		for (SkinState state : SkinState.values()) assertEquals(7, gun.resolveCustomModelData(state));
		gun.setAttachments(GunAttachments.NONE);
		assertEquals(template.resolveCustomModelData(SkinState.DEFAULT), gun.resolveCustomModelData(SkinState.DEFAULT));
	}

	private double recoil(ItemStack gun) {
		return server.live(gun).getStats().get(GunStat.RECOIL);
	}

	private static List<String> lore(ItemStack item) {
		ItemMeta meta = item.getItemMeta();
		return meta.getLore().stream().map(ChatColor::stripColor).toList();
	}

}
