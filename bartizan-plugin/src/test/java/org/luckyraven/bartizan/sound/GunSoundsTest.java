package org.luckyraven.bartizan.sound;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.sound.SoundLayer;
import org.luckyraven.bartizan.api.weapon.sound.SoundMoment;
import org.luckyraven.bartizan.api.weapon.sound.SoundSheet;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.util.ServerTick;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Gun sounds: who hears what, when and how loud")
class GunSoundsTest {

	private record Heard(Player who, String sound, float volume, float pitch, long tick, Location at) {
	}

	private final List<Heard>  heard   = new ArrayList<>();
	private final Set<Player>  pack    = new HashSet<>();
	private final World        world   = mock(World.class);
	private final List<Player> players = new ArrayList<>();
	private final GunWeapon    gun     = mock(GunWeapon.class);
	private final GunSounds    sounds  = new GunSounds((who, at, layer, isPack, volume, pitch) -> heard.add(
			new Heard(who, layer.sound(), volume, pitch, ServerTick.now(), at)), pack::contains);

	private Player shooter;
	private long   start;

	@BeforeEach
	void setUp() {
		when(world.getPlayers()).thenReturn(players);
		shooter = at(0);
		start   = ServerTick.now();
		when(gun.getSounds()).thenReturn(sheet());
		when(gun.getMagazineSize()).thenReturn(40);
		when(gun.getCurrentMagCapacity()).thenReturn(30);
	}

	private static SoundSheet sheet() {
		Map<SoundMoment, List<SoundLayer>> layers = new EnumMap<>(SoundMoment.class);
		for (SoundMoment moment : SoundMoment.values()) layers.put(moment, List.of(new SoundLayer(moment.getKey(), 1, 1, 0)));
		layers.put(SoundMoment.SHOT, List.of(new SoundLayer("Bang", 1, 1, 0), new SoundLayer("Weight", 0.5F, 1, 0)));
		layers.put(SoundMoment.ACTION, List.of(new SoundLayer("Bolt", 1, 1, 8)));
		return new SoundSheet(layers, Map.of(SoundMoment.SHOT, new SoundLayer("pack.shot", 1, 1, 0)), 160, 3, 192);
	}

	private Player at(double x) {
		Player player = mock(Player.class);
		lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
		lenient().when(player.getEyeLocation()).thenAnswer(call -> new Location(world, x, 1.6, 0));
		lenient().when(player.getWorld()).thenReturn(world);
		lenient().when(player.isOnline()).thenReturn(true);
		players.add(player);
		return player;
	}

	private void fire() {
		run(EffectHook.ON_SHOOT);
	}

	private void run(EffectHook hook) {
		sounds.onHook(gun, hook, EffectContext.builder().weapon(gun).source(shooter).build(), false);
	}

	private void ticks(int count) {
		for (int i = 0; i < count; i++) {
			ServerTick.advance(1);
			sounds.tick();
		}
	}

	private List<String> heardBy(Player who) {
		return heard.stream().filter(sound -> sound.who() == who).map(Heard::sound).toList();
	}

	@Test
	@DisplayName("near, middle and far sound, one tick later for every 10 blocks, down to 20 percent at the edge")
	void distance() {
		Player near = at(10), middle = at(50), far = at(110), edge = at(160), outside = at(161);
		fire();
		assertEquals(List.of("Bang", "Weight"), heardBy(shooter), "his own shot has no delay");
		ticks(20);

		assertEquals(List.of("Bang", "Weight", "Tail"), heardBy(near));
		assertEquals("Middle", heardBy(middle).get(0));
		assertEquals("Far", heardBy(far).get(0));
		assertEquals(List.of(), heardBy(outside));
		Heard last = heard.stream().filter(sound -> sound.who() == edge).findFirst().orElseThrow();
		assertEquals(16, last.tick() - start);
		assertEquals(0.2F, last.volume(), 0.001F);
		assertEquals(3, last.at().distance(edge.getEyeLocation()), 0.001, "it comes from his head, not from 160 blocks away");
		assertTrue(last.at().getX() < 160, "and from the side of the shooter");
	}

	@Test
	@DisplayName("a weapon with one bang only is heard with it as far as it says")
	void oneBangForAllDistances() {
		Player far = at(40);
		when(gun.getSounds()).thenReturn(
				new SoundSheet(Map.of(SoundMoment.SHOT, List.of(new SoundLayer("Zap", 1, 1, 0))), Map.of(), 64, 0, 0));
		fire();
		ticks(5);
		assertEquals(List.of("Zap"), heardBy(far));
		assertEquals(0.5F, heard.stream().filter(sound -> sound.who() == far).findFirst().orElseThrow().volume(), 0.001F);
	}

	@Test
	@DisplayName("one echo when the firing stops, not one for each shot")
	void echo() {
		for (int i = 0; i < 5; i++) {
			fire();
			ticks(2);
		}
		ticks(20);
		assertEquals(1, heardBy(shooter).stream().filter("Tail"::equals).count());
	}

	@Test
	@DisplayName("the next shot, a slot change and a stopped reload take away the waiting bolt")
	void waitingBolt() {
		fire();
		ticks(3);
		fire();
		ticks(20);
		assertEquals(1, heardBy(shooter).stream().filter("Bolt"::equals).count());

		heard.clear();
		fire();
		// also when the owner gave this moment a sound of his own
		sounds.onHook(gun, EffectHook.ON_HOLSTER, EffectContext.builder().weapon(gun).source(shooter).build(), true);
		ticks(20);
		assertEquals(0, heardBy(shooter).stream().filter("Bolt"::equals).count());
	}

	@Test
	@DisplayName("a player with the pack hears only the pack sound, everybody else the ones of Minecraft")
	void packOrMinecraft() {
		Player other = at(5);
		pack.add(shooter);
		fire();
		ticks(5);
		assertEquals("pack.shot", heardBy(shooter).get(0));
		assertTrue(heardBy(shooter).stream().noneMatch("Bang"::equals));
		assertEquals(List.of("Bang", "Weight"), heardBy(other));
	}

	@Test
	@DisplayName("eight pellets give one ding, one bell and one thud")
	void onePerTick() {
		Player victim = at(6);
		for (int i = 0; i < 8; i++) {
			EffectContext hit = EffectContext.builder().weapon(gun).source(shooter).victim(victim).build();
			sounds.onHook(gun, EffectHook.ON_HIT, hit, false);
			sounds.onHook(gun, EffectHook.ON_HEADSHOT, hit, false);
		}
		assertEquals(List.of("Impact", "Hit", "Head"), heardBy(shooter));
		assertEquals(List.of("Impact"), heardBy(victim));
	}

	@Test
	@DisplayName("the end of a magazine ticks higher and higher, the last round sounds different")
	void magazineRunsOut() {
		for (int left : new int[]{11, 10, 5, 0}) {
			when(gun.getCurrentMagCapacity()).thenReturn(left);
			fire();
		}
		List<Heard> low = heard.stream().filter(sound -> sound.sound().equals("Low_Ammo")).toList();
		assertEquals(2, low.size());
		assertTrue(low.get(1).pitch() > low.get(0).pitch());
		assertEquals(1, heardBy(shooter).stream().filter("Last_Round"::equals).count());
	}

	@Test
	@DisplayName("a player gets at most eight near sounds of others in a tick, his own are never dropped")
	void limits() {
		Player listener = at(3);
		for (int i = 0; i < 20; i++) fire();
		assertEquals(8, heardBy(listener).size());
		assertEquals(40, heardBy(shooter).size());
	}

	@Test
	@DisplayName("far away, a fast gun is heard at most every third tick")
	void distantRate() {
		Player far = at(100);
		for (int i = 0; i < 9; i++) {
			fire();
			ticks(1);
		}
		ticks(12);
		assertEquals(3, heardBy(far).stream().filter("Far"::equals).count());
	}

	@Test
	@DisplayName("an explosion bangs close by and thumps far away")
	void explosion() {
		Player near = at(120), far = at(1);
		EffectContext boom = EffectContext.builder().weapon(gun).source(shooter).impact(new Location(world, 100, 1, 0)).build();
		sounds.onHook(gun, EffectHook.ON_EXPLODE, boom, false);
		ticks(15);
		assertEquals(List.of("Explode"), heardBy(near));
		assertEquals(List.of("Explode_Far"), heardBy(far));
	}

	@Test
	@DisplayName("the lever clicks higher for automatic fire")
	void mode() {
		for (SelectiveFire mode : new SelectiveFire[]{SelectiveFire.SINGLE, SelectiveFire.BURST, SelectiveFire.AUTO}) {
			when(gun.getCurrentSelectiveFire()).thenReturn(mode);
			sounds.modeChanged(gun, shooter);
		}
		assertTrue(heard.get(0).pitch() < heard.get(1).pitch() && heard.get(1).pitch() < heard.get(2).pitch());
	}

}
