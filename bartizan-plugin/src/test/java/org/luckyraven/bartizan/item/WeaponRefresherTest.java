package org.luckyraven.bartizan.item;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.luckyraven.bartizan.attachment.AttachmentFixture;
import org.luckyraven.bartizan.attachment.AttachmentTag;
import org.luckyraven.bartizan.weapon.WeaponService;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

class WeaponRefresherTest {

	@TempDir
	Path folder;

	private AttachmentFixture server;
	private WeaponRefresher   refresher;

	@BeforeEach
	void setUp() throws Exception {
		server    = new AttachmentFixture(folder, "rifle");
		refresher = new WeaponRefresher(server.service);
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	@Test
	void refreshGivesAPlainGunAndLeavesTheSource() {
		ItemStack source = server.with(server.gun("rifle"), "grip");

		ItemStack fresh = refresher.refresh(source, null);

		assertTrue(AttachmentTag.names(fresh).isEmpty());
		assertEquals(1, AttachmentTag.names(source).size());
	}

	@Test
	void decorateKeepsTheAttachments() {
		ItemStack source = server.with(server.gun("rifle"), "grip");

		ItemStack shown = refresher.decorate(source, null);

		assertNotSame(source, shown);
		assertEquals(AttachmentTag.names(source), AttachmentTag.names(shown));
		assertEquals(WeaponService.getWeaponUUID(source), WeaponService.getWeaponUUID(shown));
	}

	@Test
	void decorateOfAPlainGunGoesThroughRefreshAsBefore() {
		ItemStack       source = server.gun("rifle");
		WeaponRefresher spied  = spy(refresher);
		doReturn(null).when(spied).refresh(source, null);

		assertNull(spied.decorate(source, null));
		verify(spied).refresh(source, null);
	}

}
