package org.luckyraven.bartizan.sound;

import com.cryptomorin.xseries.XSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.sound.SoundLayer;
import org.luckyraven.bartizan.api.weapon.sound.SoundMoment;
import org.luckyraven.bartizan.api.weapon.sound.SoundSheet;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.util.ServerTick;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * The one place that plays the sounds of weapons. It chooses for every listener: near, middle or far, the sound of the
 * resource pack or the ones of Minecraft, how loud, and how late.
 */
public final class GunSounds {

	static final double NEAR            = 32;
	static final double MIDDLE          = 80;
	/** a shot needs one tick for so many blocks */
	static final double BLOCKS_PER_TICK = 10;
	static final int    ECHO_TICKS      = 6;

	private static final double IMPACT_BLOCKS = 16;
	private static final double RELOAD_BLOCKS = 12;
	private static final int    DISTANT_TICKS = 3;
	/** how far from the head of the listener a sound starts, in the direction of its source */
	private static final double SPEAKER       = 3;

	// how many sounds of others a player gets in one tick; the far ones stop first, the passing bullet last
	private static final int LIMIT_FAR     = 4;
	private static final int LIMIT_SECOND  = 4;
	private static final int LIMIT_MIDDLE  = 6;
	private static final int LIMIT_NEAR    = 8;
	private static final int LIMIT_PASSING = 10;
	private static final int NO_LIMIT      = Integer.MAX_VALUE;

	private final Speaker                         speaker;
	private final Predicate<Player>               hasPack;
	private final PriorityQueue<Late>             late     = new PriorityQueue<>(Comparator.comparingLong(Late::due));
	private final Map<UUID, Shooter>              shooters = new HashMap<>();
	private final Map<UUID, Integer>              sent     = new HashMap<>();
	private       long                            sentTick = -1;

	GunSounds(Speaker speaker, Predicate<Player> hasPack) {
		this.speaker = speaker;
		this.hasPack = hasPack;
	}

	public static GunSounds start(JavaPlugin plugin) {
		GunSounds sounds = new GunSounds(GunSounds::send, PackCheck::hasPack);
		Bukkit.getScheduler().runTaskTimer(plugin, sounds::tick, 1L, 1L);
		return sounds;
	}

	private static void send(Player listener, Location from, SoundLayer layer, boolean pack, float volume, float pitch) {
		if (pack) listener.playSound(from, layer.sound(), SoundCategory.PLAYERS, volume, pitch);
		else XSound.of(layer.sound())
		           .map(XSound::get)
		           .ifPresent(sound -> listener.playSound(from, sound, SoundCategory.PLAYERS, volume, pitch));
	}

	/**
	 * What a weapon does, as the effects see it.
	 *
	 * @param replaced a sound in the effects of the weapon stands for the sounds of this moment
	 */
	public void onHook(Weapon weapon, EffectHook hook, EffectContext ctx, boolean replaced) {
		SoundSheet   sheet  = weapon.getSounds();
		LivingEntity source = ctx.getSource();
		if (source == null) return;

		// the bolt of the last shot does not sound into this one, nor out of a gun that is away
		if (hook == EffectHook.ON_SHOOT || hook == EffectHook.ON_HOLSTER || hook == EffectHook.ON_RELOAD_CANCEL) {
			handsFree(source);
		}
		if (sheet == null || replaced) return;

		switch (hook) {
			case ON_SHOOT -> shot(weapon, sheet, source);
			case ON_HIT -> {
				LivingEntity victim = ctx.getVictim();
				Location     at     = ctx.getImpact() != null ? ctx.getImpact() : victim == null ? null : victim.getEyeLocation();
				if (at != null && (victim == null || once(victim, SoundMoment.IMPACT))) around(sheet, SoundMoment.IMPACT, at, IMPACT_BLOCKS, source, false);
				ownOnce(sheet, SoundMoment.HIT, source);
			}
			case ON_HEADSHOT -> ownOnce(sheet, SoundMoment.HEAD, source);
			case ON_CRITICAL -> ownOnce(sheet, SoundMoment.CRITICAL, source);
			case ON_KILL -> ownOnce(sheet, SoundMoment.KILL, source);
			case ON_EMPTY -> own(sheet, SoundMoment.EMPTY, source, false);
			case ON_RELOAD_START -> reload(sheet, SoundMoment.RELOAD_START, source);
			case ON_RELOAD_END -> reload(sheet, SoundMoment.RELOAD_END, source);
			case ON_SCOPE_IN -> own(sheet, SoundMoment.AIM_IN, source, true);
			case ON_SCOPE_OUT -> own(sheet, SoundMoment.AIM_OUT, source, true);
			case ON_EQUIP -> own(sheet, SoundMoment.EQUIP, source, true);
			case ON_EXPLODE -> explosion(sheet, ctx.getImpact(), source);
			default -> {
			}
		}
	}

	/** A magazine or one round went into the gun. */
	public void inserted(Weapon weapon, Player player) {
		if (weapon.getSounds() != null) reload(weapon.getSounds(), SoundMoment.RELOAD_INSERT, player);
	}

	public void modeChanged(Weapon weapon, Player player) {
		if (weapon.getSounds() == null) return;
		SelectiveFire mode  = weapon.getCurrentSelectiveFire();
		float         pitch = mode == SelectiveFire.AUTO ? 1.3F : mode == SelectiveFire.BURST ? 1.15F : 1;
		play(weapon.getSounds(), SoundMoment.MODE, player, player.getEyeLocation(), 1, pitch, 0, NO_LIMIT, player, true);
	}

	/** A bullet flew past this player; {@code nearest} is where it came closest. */
	public void passed(Weapon weapon, Player listener, Location nearest, @Nullable LivingEntity shooter) {
		SoundSheet sheet = weapon.getSounds();
		if (sheet != null) play(sheet, SoundMoment.PASS, listener, nearest, 1, 1, 0, LIMIT_PASSING, shooter, false);
	}

	/** A hit of this weapon broke a piece of armour. */
	public void armorBroke(Weapon weapon, @Nullable LivingEntity shooter, LivingEntity victim) {
		if (weapon.getSounds() == null) return;
		if (shooter != null) own(weapon.getSounds(), SoundMoment.ARMOR_BREAK, shooter, false);
		own(weapon.getSounds(), SoundMoment.ARMOR_BREAK, victim, false);
	}

	/** The gun left the hand: what the hand was about to do is not heard any more. */
	public void handsFree(LivingEntity owner) {
		late.removeIf(sound -> sound.hand() && owner.getUniqueId().equals(sound.owner()));
	}

	public void forget(LivingEntity owner) {
		handsFree(owner);
		shooters.remove(owner.getUniqueId());
		sent.remove(owner.getUniqueId());
	}

	void tick() {
		long now = ServerTick.now();
		while (!late.isEmpty() && late.peek().due() <= now) {
			Late   sound    = late.poll();
			Player listener = sound.listener();
			if (listener.isOnline() && listener.getWorld().equals(sound.from().getWorld())) sound.play(this);
		}
		for (Shooter shooter : List.copyOf(shooters.values())) {
			if (shooter.echoAt < 0 || shooter.echoAt > now) continue;
			shooter.echoAt = -1;
			around(shooter.sheet, SoundMoment.TAIL, shooter.from, MIDDLE, shooter.source, true);
		}
		shooters.values().removeIf(shooter -> shooter.echoAt < 0 && now - shooter.lastUse > 200);
	}

	private void shot(Weapon weapon, SoundSheet sheet, LivingEntity source) {
		Location from    = source.getEyeLocation();
		World    world   = from.getWorld();
		Shooter  shooter = shooter(source);
		long     now     = ServerTick.now();
		if (world == null) return;

		boolean distant = now - shooter.distant >= DISTANT_TICKS;
		if (distant) shooter.distant = now;
		shooter.sheet  = sheet;
		shooter.from   = from;
		shooter.echoAt = sheet.layers(SoundMoment.TAIL).isEmpty() ? -1 : now + ECHO_TICKS;

		double  heard   = sheet.getHeardBlocks();
		boolean oneBang = !has(sheet, SoundMoment.MIDDLE) && !has(sheet, SoundMoment.FAR);
		for (Player listener : world.getPlayers()) {
			if (listener.equals(source)) {
				float pitch = random();
				play(sheet, SoundMoment.SHOT, listener, from, 1, pitch, 0, NO_LIMIT, source, false);
				play(sheet, SoundMoment.ACTION, listener, from, 1, 1, 0, NO_LIMIT, source, true);
				magazine(weapon, sheet, listener);
				continue;
			}
			double distance = listener.getEyeLocation().distance(from);
			if (distance > heard) continue;
			SoundMoment moment = distance <= NEAR || oneBang ? SoundMoment.SHOT : distance <= MIDDLE ? SoundMoment.MIDDLE : SoundMoment.FAR;
			if (distance > NEAR && !distant) continue;
			play(sheet, moment, listener, from, loudness(distance, heard), random(), delay(distance),
			     moment == SoundMoment.SHOT ? LIMIT_NEAR : moment == SoundMoment.MIDDLE ? LIMIT_MIDDLE : LIMIT_FAR, source,
			     false);
		}
	}

	/** The last quarter of a magazine, at most ten rounds, ticks higher and higher; the last round sounds different. */
	private void magazine(Weapon weapon, SoundSheet sheet, Player shooter) {
		if (!(weapon instanceof GunWeapon) || weapon.getMagazineSize() < 4) return;
		int left = weapon.getCurrentMagCapacity(), few = Math.min(10, weapon.getMagazineSize() / 4);
		if (left == 0) own(sheet, SoundMoment.LAST_ROUND, shooter, false);
		else if (left <= few) {
			play(sheet, SoundMoment.LOW_AMMO, shooter, shooter.getEyeLocation(), 1, 1 + 0.5F * (few - left) / few, 0,
			     NO_LIMIT, shooter, false);
		}
	}

	private void explosion(SoundSheet sheet, @Nullable Location at, LivingEntity source) {
		if (at == null || at.getWorld() == null) return;
		double heard = sheet.getExplodeHeardBlocks();
		for (Player listener : at.getWorld().getPlayers()) {
			double distance = listener.getEyeLocation().distance(at);
			if (distance > heard) continue;
			boolean near = distance <= NEAR;
			play(sheet, near ? SoundMoment.EXPLODE : SoundMoment.EXPLODE_FAR, listener, at, loudness(distance, heard),
			     random(), delay(distance), near ? LIMIT_NEAR : LIMIT_FAR, source, false);
		}
	}

	private void reload(SoundSheet sheet, SoundMoment moment, LivingEntity source) {
		own(sheet, moment, source, true);
		Location from = source.getEyeLocation();
		if (from.getWorld() == null) return;
		for (Player listener : from.getWorld().getPlayers()) {
			double distance = listener.getEyeLocation().distance(from);
			if (listener.equals(source) || distance > RELOAD_BLOCKS) continue;
			play(sheet, moment, listener, from, loudness(distance, RELOAD_BLOCKS), 1, 0, LIMIT_MIDDLE, source, true);
		}
	}

	private void around(SoundSheet sheet, SoundMoment moment, Location at, double blocks, LivingEntity source,
	                    boolean delayed) {
		if (at.getWorld() == null) return;
		for (Player listener : at.getWorld().getPlayers()) {
			double distance = listener.getEyeLocation().distance(at);
			if (distance > blocks) continue;
			boolean own = delayed && listener.equals(source);
			play(sheet, moment, listener, at, loudness(distance, blocks), 1, delayed ? delay(distance) : 0,
			     own ? NO_LIMIT : delayed ? LIMIT_FAR : LIMIT_NEAR, source, false);
		}
	}

	private void ownOnce(SoundSheet sheet, SoundMoment moment, LivingEntity source) {
		if (source instanceof Player && once(source, moment)) own(sheet, moment, source, false);
	}

	private void own(SoundSheet sheet, SoundMoment moment, LivingEntity owner, boolean hand) {
		if (owner instanceof Player player) {
			play(sheet, moment, player, player.getEyeLocation(), 1, 1, 0, NO_LIMIT, owner, hand);
		}
	}

	private void play(SoundSheet sheet, SoundMoment moment, Player listener, Location from, double loudness, float pitch,
	                  int delay, int limit, @Nullable LivingEntity owner, boolean hand) {
		SoundLayer pack = sheet.pack(moment);
		UUID       id   = owner == null ? null : owner.getUniqueId();
		if (pack != null && hasPack.test(listener)) {
			queue(listener, from, pack, true, loudness, pitch, delay, limit, id, hand);
			return;
		}
		boolean first = true;
		for (SoundLayer layer : sheet.layers(moment)) {
			queue(listener, from, layer, false, loudness, pitch, delay,
			      first || limit == NO_LIMIT ? limit : Math.min(limit, LIMIT_SECOND), id, hand);
			first = false;
		}
	}

	private void queue(Player listener, Location from, SoundLayer layer, boolean pack, double loudness, float pitch,
	                   int delay, int limit, @Nullable UUID owner, boolean hand) {
		int  wait  = delay + layer.after();
		Late sound = new Late(ServerTick.now() + wait, listener, from, layer, pack, (float) (layer.volume() * loudness),
		                      Math.max(0.5F, Math.min(2, layer.pitch() * pitch)), limit, owner, hand);
		if (wait == 0) sound.play(this);
		else late.add(sound);
	}

	/** @return {@code false} when this player has heard enough in this tick */
	private boolean mayHear(Player listener, int limit) {
		if (limit == NO_LIMIT) return true;
		if (sentTick != ServerTick.now()) {
			sentTick = ServerTick.now();
			sent.clear();
		}
		int count = sent.getOrDefault(listener.getUniqueId(), 0);
		if (count >= limit) return false;
		sent.put(listener.getUniqueId(), count + 1);
		return true;
	}

	private boolean once(LivingEntity who, SoundMoment moment) {
		Long before = shooter(who).last.put(moment, ServerTick.now());
		return before == null || before != ServerTick.now();
	}

	private Shooter shooter(LivingEntity source) {
		Shooter shooter = shooters.computeIfAbsent(source.getUniqueId(), id -> new Shooter());
		shooter.source  = source;
		shooter.lastUse = ServerTick.now();
		return shooter;
	}

	private static boolean has(SoundSheet sheet, SoundMoment moment) {
		return !sheet.layers(moment).isEmpty() || sheet.pack(moment) != null;
	}

	private static int delay(double distance) {
		return (int) (distance / BLOCKS_PER_TICK);
	}

	/** A straight line from full to 20 percent at the edge. */
	private static double loudness(double distance, double edge) {
		return edge <= 0 ? 0 : 1 - 0.8 * Math.min(1, distance / edge);
	}

	private static float random() {
		return 0.97F + ThreadLocalRandom.current().nextFloat() * 0.06F;
	}

	/** Plays one sound to one player. */
	@FunctionalInterface
	interface Speaker {

		void play(Player listener, Location from, SoundLayer layer, boolean pack, float volume, float pitch);

	}

	private static final class Shooter {

		private final Map<SoundMoment, Long> last    = new EnumMap<>(SoundMoment.class);
		private       LivingEntity           source;
		private       SoundSheet             sheet;
		private       Location               from;
		private       long                   distant = -DISTANT_TICKS;
		private       long                   echoAt  = -1;
		private       long                   lastUse;

	}

	/** @param hand the owner's hand does it, so it ends when the gun leaves the hand */
	private record Late(long due, Player listener, Location from, SoundLayer layer, boolean pack, float volume,
	                    float pitch, int limit, @Nullable UUID owner, boolean hand) {

		private void play(GunSounds sounds) {
			if (!sounds.mayHear(listener, limit)) return;
			// close to the head, so Minecraft does not make it quieter a second time
			Location head = listener.getEyeLocation(), at = from;
			Vector   way  = from.toVector().subtract(head.toVector());
			if (way.length() > SPEAKER) at = head.clone().add(way.normalize().multiply(SPEAKER));
			sounds.speaker.play(listener, at, layer, pack, volume, pitch);
		}

	}

}
