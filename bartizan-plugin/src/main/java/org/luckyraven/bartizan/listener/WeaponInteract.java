package org.luckyraven.bartizan.listener;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.dto.ReloadData;
import org.luckyraven.bartizan.api.weapon.reload.ReloadType;
import org.luckyraven.bartizan.util.ServerTick;
import org.luckyraven.keystone.bean.autowire.AutowireTarget;
import org.luckyraven.keystone.bean.listener.ListenerHandler;
import org.luckyraven.keystone.npc.NpcSupport;
import org.luckyraven.bartizan.api.combat.CombatEligibility;
import org.luckyraven.keystone.timer.CountdownTimer;
import org.luckyraven.keystone.timer.RepeatingTimer;
import org.luckyraven.keystone.timer.Timer;
import org.luckyraven.bartizan.api.weapon.SelectiveFire;
import org.luckyraven.bartizan.api.weapon.Weapon;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.HandlingData;
import org.luckyraven.bartizan.weapon.CircumstanceRules;
import org.luckyraven.bartizan.weapon.ScopeToggle;
import org.luckyraven.bartizan.weapon.TriggerRelease;
import org.luckyraven.bartizan.weapon.WeaponService;
import org.luckyraven.bartizan.api.weapon.dto.ScopeData;
import org.luckyraven.bartizan.api.weapon.dto.ScopeType;
import org.luckyraven.bartizan.effect.EffectContext;
import org.luckyraven.bartizan.effect.EffectRunner;
import org.luckyraven.bartizan.fire.PluginFireRegistry;
import org.luckyraven.bartizan.api.raytrace.WeaponRaytracer;
import org.luckyraven.bartizan.scope.SpyglassScopeTask;
import org.luckyraven.bartizan.weapon.action.BeamAction;
import org.luckyraven.bartizan.api.weapon.BeamWeapon;
import org.luckyraven.bartizan.api.weapon.modifiers.BlockDamageManager;
import org.luckyraven.bartizan.api.weapon.modifiers.WeaponBlockBreakEvent;
import org.luckyraven.bartizan.status.StatusEffectService;
import org.luckyraven.bartizan.weapon.action.BiologicalAction;
import org.luckyraven.bartizan.weapon.action.ChargeController;
import org.luckyraven.bartizan.api.weapon.BiologicalWeapon;
import org.luckyraven.bartizan.weapon.action.FullAutoTask;
import org.luckyraven.bartizan.weapon.action.GunFireDispatcher;
import org.luckyraven.bartizan.api.weapon.GunWeapon;
import org.luckyraven.bartizan.weapon.action.IncendiaryAction;
import org.luckyraven.bartizan.api.weapon.IncendiaryWeapon;
import org.luckyraven.bartizan.weapon.action.MeleeAction;
import org.luckyraven.bartizan.api.weapon.MeleeWeapon;
import org.luckyraven.bartizan.weapon.action.ThrowableAction;
import org.luckyraven.bartizan.api.weapon.ThrowableWeapon;
import org.luckyraven.bartizan.util.EmptyMagSoundGate;
import org.luckyraven.bartizan.util.InteractionEntity;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

@ListenerHandler
@AutowireTarget({WeaponService.class, WeaponRaytracer.class, PluginFireRegistry.class, CombatEligibility.class,
                EffectRunner.class, BlockDamageManager.class, StatusEffectService.class, SpyglassScopeTask.class})
public class WeaponInteract implements Listener {

	/**
	 * How often a held right-click reaches the server: a vanilla client re-sends USE_ITEM every 4 ticks
	 * ({@code Minecraft#rightClickDelay}) while the button is held on an item it is not "using", and sends nothing at
	 * all on release. So a hold is only visible as that repeat stream, and a release only as the repeat that fails to
	 * arrive. AUTO fire ends once more than this many ticks pass since the last repeat - the earliest point a steady
	 * hold can be told apart from a release, so the last round lands at most 4 ticks after the physical release (the
	 * next repeat's own tick, if it had come). With {@link TriggerRelease exact release detection} a gun's hold is the
	 * vanilla use state instead, and this window only decides while that state has not started (see
	 * {@link WeaponData#stillHeld(Player, int)}).
	 */
	static final int TRIGGER_REPEAT_TICKS = 4;

	/** Farther than any mode reaches, and wider than a body: the target may have moved since the client's click. */
	private static final double CLICK_REACH = 6, CLICK_SLACK = 1;

	/**
	 * Idle window, in ticks, for the SINGLE/BURST press-hold re-arm and the charge release: one repeat interval plus
	 * one tick of slack, so a repeat whose packet lands a tick late (network jitter, or the client's tick drifting
	 * against the server's) can't re-arm the trigger mid-hold - a second shot - or release a charge early. Each
	 * extra tick of slack delays the re-arm after a real release by a tick (a slower tap-fire), hence just the one.
	 * AUTO fire and the flamethrower spray get no slack: a late repeat there only ends the burst and starts a fresh
	 * one on the same tick, whose first round fires synchronously in the press.
	 */
	static final int PRESS_RELEASE_TICKS = TRIGGER_REPEAT_TICKS + 1;

	/**
	 * Floor on the fire-rate lock ({@link GunFireDispatcher#lock}), in ticks - one repeat interval, so a throwable,
	 * a denied press or a very fast-cooldown incendiary press can't re-trigger faster than a fresh press every repeat.
	 */
	private static final long MIN_PRESS_LOCK_TICKS = TRIGGER_REPEAT_TICKS;

	/**
	 * Length of one Minecraft tick in real-time milliseconds. Used to convert tick-denominated cooldowns to wall-clock
	 * deadlines for the press lock map (Spigot has no portable {@code Server#getCurrentTick}).
	 */
	private static final long MILLIS_PER_TICK = 50L;

	/**
	 * Dedup window for the two events Spigot delivers when a player left-clicks an entity with a melee weapon: the
	 * USE_ENTITY/ATTACK packet fires {@link EntityDamageByEntityEvent} and the companion swing-arm packet fires
	 * {@link PlayerInteractEvent} with {@code LEFT_CLICK_AIR}. Both reach this listener and would otherwise both call
	 * {@link MeleeAction#activate(Player)}, doubling the damage and the resulting kill credit. 150ms (≈3 ticks) is
	 * comfortably wider than the worst-case packet-delivery split between the two events while staying tight enough not
	 * to throttle real follow-up swings, which are gated by the configured weapon cooldown anyway.
	 */
	private static final long MELEE_DEDUP_WINDOW_MS = 150L;

	/**
	 * How long a left_click gun's arm must have rested since its last shot before the button counts as released (see
	 * {@link #isLeftStillDown}): more than one tick, so that a held button survives a tick of network jitter.
	 */
	private static final long LEFT_RELEASE_MS = 75L;

	private final JavaPlugin         plugin;
	private final WeaponService      weaponService;
	private final WeaponRaytracer    raytracer;
	private final PluginFireRegistry fireRegistry;
	private final CombatEligibility  combatEligibility;
	private final EffectRunner       effectRunner;
	private final BlockDamageManager blockDamageManager;
	private final StatusEffectService statusService;
	private final SpyglassScopeTask  spyglassScopeTask;

	private final Map<UUID, AtomicReference<WeaponData>> continuousFire;
	/**
	 * {@code Information.Equip_Delay} gate — dedicated map, seeded in {@link #equip} and cleared on weapon
	 * swap. Kept separate from {@link GunFireDispatcher}'s shared fire-rate map: that map also carries the per-shot
	 * fire cooldown, rewritten on every shot by {@link #engagePressHoldWatchdog}, so sharing it here
	 * would refuse the scope toggle for the whole fire-rate window after every shot, not just after an equip.
	 */
	private final Map<UUID, Long>                        equipDelayUntil;
	/**
	 * SINGLE/BURST held-trigger gate. After a SINGLE/BURST shot fires, an entry is inserted here for the weapon and a
	 * per-tick release check is scheduled. While the entry exists, all incoming RMB events for the weapon are
	 * dropped — this is what enforces one-shot-per-press despite Spigot's repeated PlayerInteractEvent stream while RMB
	 * is held. The check removes the entry once the trigger is released - more than {@link #PRESS_RELEASE_TICKS}
	 * ticks without a repeat, or the gun's use state ending under {@link TriggerRelease exact release detection} -
	 * at which point the trigger is re-armed for the next press.
	 *
	 * <p>This is orthogonal to {@link GunFireDispatcher}'s shared fire-rate gate (weapons-roadmap.md gate {@code HP}
	 * review — moved out of this class so {@code WeaponSelectiveFireChangeListener}'s scoped F fire goes through the
	 * same map): that gate enforces the weapon's natural fire rate across separate presses, while this map enforces
	 * "one shot per press" across the lifetime of a single hold.
	 */
	private final Map<UUID, AtomicReference<WeaponData>> pressHoldState;
	/**
	 * The last shot of each left_click gun, which takes the place of {@link #pressHoldState} for them (BZ-EV-38, see
	 * {@link #isLeftStillDown}).
	 */
	private final Map<UUID, LeftClickShot>               leftClickShots;
	/**
	 * The running charge of each charge-then-release weapon (biological, beam), from the press until the per-tick
	 * check in {@link #handleChargeHold} sees RMB released, or {@link #cancelCharge} ends it.
	 */
	private final Map<UUID, ChargeController>            charges;
	/** The server tick of the last click on the trigger of each gun, held or not (see {@link #isNewPress}). */
	private final Map<UUID, Long>                        lastFireClick;
	private final Map<UUID, FullAutoTask>                autoTasks;
	private final Map<UUID, RepeatingTimer>              activeTasks;
	private final Map<UUID, Long>                        meleeCooldowns;
	/**
	 * Per-weapon timestamp of the last melee swing that was actually fired, in milliseconds. Used to dedup the
	 * companion {@link PlayerInteractEvent}/{@link EntityDamageByEntityEvent} pair Spigot delivers for a single
	 * left-click on an entity — the two events can land in the same tick or in adjacent ticks depending on packet
	 * order, so a tick-based dedup window is unreliable. Anything within {@link #MELEE_DEDUP_WINDOW_MS} of the last
	 * recorded swing is treated as the second half of the same click and dropped.
	 */
	private final Map<UUID, Long>                        lastMeleeSwingMs;
	/**
	 * Per-player timestamp of the last left click handled by {@link #handleClickBoxSwing}, in milliseconds, until the
	 * arm swing of that same click uses it up (see {@link #isClickBoxSwing}).
	 */
	private final Map<UUID, Long>                        lastClickBoxMs;
	/**
	 * The weapon each player is zoomed in with, for as long as {@link #watchZoom} looks after it.
	 */
	private final Map<UUID, Weapon>                      zoomed;
	/**
	 * Players whose client was seen sending a right-click while the server held its gun's use state - a client in
	 * the use state sends none, so this one does not follow it (an older or Bedrock client through ViaBackwards,
	 * ViaRewind or Geyser on a proxy, where {@link TriggerRelease}'s plugin check can't see them). Their guns use the
	 * repeat-based fallback until they quit. A false positive only costs that fallback: the one legit way here is a
	 * gun item gaining the use state while its slot update is still more than a repeat interval (200 ms) away.
	 */
	private final Set<UUID>                              repeatClients;
	/**
	 * The hold the press being handled built on its use starting ({@code useStarts}), until {@link #onUseDecided}
	 * sees whether it really did. Main thread only, like every event handler here.
	 */
	@Nullable
	private WeaponData                                   pendingUse;

	public WeaponInteract(JavaPlugin plugin, WeaponService weaponService, WeaponRaytracer raytracer,
	                      PluginFireRegistry fireRegistry, CombatEligibility combatEligibility,
	                      EffectRunner effectRunner, BlockDamageManager blockDamageManager,
	                      StatusEffectService statusService, SpyglassScopeTask spyglassScopeTask) {
		this.plugin             = plugin;
		this.weaponService      = weaponService;
		this.raytracer          = raytracer;
		this.fireRegistry       = fireRegistry;
		this.combatEligibility  = combatEligibility;
		this.effectRunner       = effectRunner;
		this.blockDamageManager = blockDamageManager;
		this.statusService      = statusService;
		this.spyglassScopeTask  = spyglassScopeTask;
		this.continuousFire     = new ConcurrentHashMap<>();
		this.equipDelayUntil    = new ConcurrentHashMap<>();
		this.pressHoldState     = new ConcurrentHashMap<>();
		this.leftClickShots     = new ConcurrentHashMap<>();
		this.charges            = new ConcurrentHashMap<>();
		this.lastFireClick      = new ConcurrentHashMap<>();
		this.autoTasks          = new ConcurrentHashMap<>();
		this.activeTasks        = new ConcurrentHashMap<>();
		this.meleeCooldowns     = new ConcurrentHashMap<>();
		this.lastMeleeSwingMs   = new ConcurrentHashMap<>();
		this.lastClickBoxMs     = new ConcurrentHashMap<>();
		this.zoomed             = new ConcurrentHashMap<>();
		this.repeatClients      = ConcurrentHashMap.newKeySet();
		instance                = this;
	}

	/**
	 * // ponytail: single mutable holder, not a proper DI seam - mirrors {@code ExplosionHandler.get()}. Like that
	 * class, {@code WeaponQuitCleanupListener} is a sibling {@code @ListenerHandler} bean, and Keystone's listener
	 * scan never registers a listener instance back into the {@code DependencyContainer} for another bean to
	 * constructor-inject, so a static accessor to the one instance is the smallest way to reach it (bug docket
	 * BZ-EV-01). Upgrade path: once {@code WeaponInteract} is reachable through the bean graph, thread it through
	 * {@code WeaponQuitCleanupListener}'s constructor instead.
	 */
	@Nullable
	private static WeaponInteract instance;

	@Nullable
	public static WeaponInteract get() {
		return instance;
	}

	@EventHandler
	public void onPlayerInteract(PlayerInteractEvent event) {
		Player    player = event.getPlayer();
		ItemStack item   = event.getItem();
		Weapon    weapon = weaponService.validateAndGetWeapon(player, item);

		pendingUse = null;

		boolean leftClick = event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK;
		boolean rightClick = event.getAction() == Action.RIGHT_CLICK_AIR ||
		                     event.getAction() == Action.RIGHT_CLICK_BLOCK;

		// A Material: CROSSBOW weapon carries the gate-HP aim-pose arrow (Weapon#applyCrossbowChargedProjectile),
		// which makes the item a LOADED crossbow as far as the client/server are concerned - any right-click that
		// reaches an exit below without denying the vanilla item use (isDead/!canBeHit, sneak + right-click on a
		// left_click-trigger weapon, right-click during Equip_Delay, scoped-but-Level:-0) would otherwise fire a
		// real vanilla arrow. DENY for every weapon-tagged item, including one that no longer resolves (its type was
		// removed from config - BZ-EV-16); the spyglass branch below still overrides it with ALLOW (last write wins).
		if (rightClick && (weapon != null || weaponService.getHeldWeaponName(item) != null)) {
			event.setUseItemInHand(Event.Result.DENY);
		}

		if (weapon == null) return;

		// Off-hand weapons are inert (Dual_Wield is Missing, gate HN): an OFF_HAND use threw an off-hand grenade
		// while ThrowableAction took the item from the main hand, and a gun in each hand fired both on one click
		// (BZ-EV-11, BZ-EV-12). The vanilla use stays denied above.
		if (event.getHand() == EquipmentSlot.OFF_HAND) return;

		if (player.isDead() || !combatEligibility.canBeHit(player)) return;

		// Shoot.Trigger: left_click (guns only) swaps which click fires and which toggles scope. Every other WM
		// trigger type is deliberately unsupported.
		// A right click on an entity arrives as PlayerInteractEntityEvent, which never fires a left_click gun (see
		// onPlayerInteractWithEntity); the USE_ITEM that follows it lands here and scopes.
		boolean gunLeftTrigger = weapon instanceof GunWeapon && isLeftClickTrigger(weapon);
		boolean scopeClick     = gunLeftTrigger ? rightClick : leftClick;
		boolean fireClick      = gunLeftTrigger ? leftClick : rightClick;

		// scope toggle for any weapon type that has a scope configured
		ScopeData scopeData     = weapon.getScopeData();
		boolean   spyglassScope = scopeData != null && scopeData.getType() == ScopeType.SPYGLASS;
		// Type: spyglass scopes even at Level: 0 - the vanilla use is the point, the extra SLOWNESS is optional.
		// No scope configured: the click falls through to the weapon's own action (BZ-EV-03, a plain melee swing).
		boolean   validateScope = scopeData != null && (scopeData.getLevel() > 0 || spyglassScope);

		if (scopeClick && !player.isSneaking() && validateScope && !weapon.isReloading() &&
		    !isEquipDelayActive(pressKey(weapon, player))) {
			event.setUseInteractedBlock(Event.Result.DENY);
			// Type: spyglass lets the vanilla use through instead of swallowing it - the client drives its own
			// zoom/raised-arm/movement-slowdown/scope-overlay off that use, no packets or NMS involved (weapons-
			// roadmap.md gate HP). Every other scope keeps DENY, today's behaviour.
			event.setUseItemInHand(spyglassScope ? Event.Result.ALLOW : Event.Result.DENY);

			if (event.getAction() == Action.LEFT_CLICK_AIR && isClickBoxSwing(player)) return;

			boolean scopingIn = ScopeToggle.apply(weapon, player, weaponService, effectRunner);

			// Scope-out for a spyglass weapon is driven by SpyglassScopeTask's isHandRaised() poll, not a second
			// click - the client won't send another PlayerInteractEvent while the item is in use.
			if (scopingIn && spyglassScope) spyglassScopeTask.register(player, weapon);
			else if (scopingIn) watchZoom(player, weapon);

			return;
		}

		// dispatch non-GUN types before any gun-specific logic
		if (!(weapon instanceof GunWeapon gunWeapon)) {
			handleNonGunInteract(event, player, weapon, leftClick, rightClick);
			return;
		}

		// Exact trigger release: the server has to enter the use state the client predicted for the gun, or it never
		// sees the hold at all (and Spigot, unlike Paper, never tells the client to drop it) - so an exact gun's
		// right-click keeps its vanilla use, once its item carries the never-finishing consumable that use now is.
		if (rightClick && player.isHandRaised() && TriggerRelease.isExact(gunWeapon)) {
			repeatClients.add(player.getUniqueId());
		}
		boolean exactUse = rightClick && exact(gunWeapon, player) && TriggerRelease.carriesUseState(item);
		// The use this press lets through starts right after the event, in the same packet - unless it is a
		// use-on-block (the client may not follow it with the USE_ITEM a use needs) or the material is on a cooldown
		// (vanilla refuses the use). Assumed up front, so a tap released before the next tick still counts as
		// released; onUseDecided takes it back if the press itself, or another plugin, stops the use after all.
		boolean useStarts = exactUse && event.getAction() == Action.RIGHT_CLICK_AIR &&
		                    !player.hasCooldown(item.getType());

		// no interruption while the weapon is reloading — but Shoot.Circumstance.Reloading: deny must still fire
		// ON_DENY on the press that triggered it, so the circumstance check runs BEFORE this early return. When
		// Reloading is unconfigured (or every configured circumstance is satisfied), firstDenied is null and the
		// early return stays exactly as silent as before.
		boolean newPress = fireClick && isNewPress(gunWeapon);
		if (gunWeapon.isReloading() && !(newPress && stopsForShot(player, gunWeapon))) {
			if (fireClick) {
				HandlingData.Circumstance denied = CircumstanceRules.firstDenied(player, gunWeapon);
				if (denied != null) fireDeny(gunWeapon, player, denied.key());
			}
			// the use stays denied too: nothing resumes a use state when the reload ends, while Paper keeps a denied
			// client on its repeats, which carry the fire on for as long as the button really is held
			event.setCancelled(true);
			return;
		}

		if (!fireClick) return;

		// cancel block interaction - which also skips the item's own use-on-block (a hoe tilling, an axe stripping)
		// even when the item use itself is allowed
		event.setUseInteractedBlock(Event.Result.DENY);
		event.setUseItemInHand(exactUse ? Event.Result.ALLOW : Event.Result.DENY);

		boolean leftOnBlock = gunLeftTrigger && event.getAction() == Action.LEFT_CLICK_BLOCK;
		if (gunLeftTrigger && isLeftStillDown(gunWeapon.getUuid(), leftOnBlock)) return;

		SelectiveFire selectiveFire = gunWeapon.getCurrentSelectiveFire();


		if (selectiveFire == SelectiveFire.AUTO) {
			// handle the AUTO mode with full auto task
			shootFullAuto(gunWeapon, player, item, useStarts);
		} else {
			// handle the BURST and SINGLE modes
			shootOtherModes(gunWeapon, player, useStarts);
		}

		LeftClickShot leftShot = leftClickShots.get(gunWeapon.getUuid());
		if (leftOnBlock && leftShot != null) leftShot.onBlock = true;

		// The press can put the gun's material on a cooldown itself (a Cooldown effect on the shot, or
		// HUD.Reload_Item_Cooldown on an empty magazine's reload): vanilla then refuses the use the client already
		// predicted, and tells it nothing. Denied, Paper resyncs the client back onto its repeats.
		if (useStarts && player.hasCooldown(item.getType())) event.setUseItemInHand(Event.Result.DENY);
	}

	@EventHandler
	public void onBlockPlace(BlockPlaceEvent event) {
		if (!cancelsBreakBlocks(event.getPlayer())) return;

		event.setCancelled(true);
	}

	@EventHandler
	public void onBlockBreak(BlockBreakEvent event) {
		// BZ-RT-01: a WeaponBlockBreakEvent is Bartizan's own synthetic event for a weapon-caused break, fired so a
		// *third-party* protection plugin can veto it - the shooter is always holding the weapon that fired it, so
		// this anti-mining listener must not veto it against itself (Information.Cancel.Break_Blocks defaults to
		// true and no shipped weapon turns it off, which would otherwise cancel every weapon-caused block break).
		if (event instanceof WeaponBlockBreakEvent) return;

		if (!cancelsBreakBlocks(event.getPlayer())) return;

		event.setCancelled(true);
	}

	/**
	 * {@code Information.Cancel.Arm_Swing} (default {@code false}): cancels the left-click arm-swing animation
	 * while holding a weapon configured with the flag. Also counts the swings for {@link #isLeftStillDown}.
	 */
	@EventHandler
	public void onPlayerAnimation(PlayerAnimationEvent event) {
		if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;

		Player    player = event.getPlayer();
		ItemStack item   = player.getInventory().getItemInMainHand();
		if (!weaponService.isWeapon(item)) return;

		Weapon weapon = weaponService.validateAndGetWeapon(player, item);
		if (weapon == null) return;

		LeftClickShot leftShot = leftClickShots.get(weapon.getUuid());
		if (leftShot != null) leftShot.swings++;

		HandlingData handling = weapon.getHandlingData();
		if (handling != null && handling.getCancel().armSwing()) {
			event.setCancelled(true);
		}
	}

	@EventHandler
	public void onPlayerInteractWithEntity(PlayerInteractEntityEvent event) {
		Player    player = event.getPlayer();
		ItemStack item   = player.getInventory().getItemInMainHand();

		if (!weaponService.isWeapon(item)) return;
		if (isNpc(event.getRightClicked())) return;
		// a click box whose plugin already used the click, for example to seat the player in a car
		if (event.isCancelled() && InteractionEntity.matches(event.getRightClicked())) return;
		event.setCancelled(true);

		if (player.isDead() || !combatEligibility.canBeHit(player)) return;

		Weapon weapon = weaponService.validateAndGetWeapon(player, item);
		if (weapon == null) return;

		// non-GUN types: no right-click-on-entity behavior, they act on the USE_ITEM that follows
		if (!(weapon instanceof GunWeapon gunWeapon)) {
			handleClickBoxUse(event, item);
			return;
		}

		// Shoot.Trigger: left_click - right click is the scope input, never a shot (BZ-EV-14). Not scoped here: the
		// client follows up with a USE_ITEM that reaches onPlayerInteract as RIGHT_CLICK_AIR and scopes there, and
		// cycleScope toggles, so scoping in both handlers would scope straight back out.
		if (isLeftClickTrigger(gunWeapon)) {
			handleClickBoxUse(event, item);
			return;
		}

		if (gunWeapon.isReloading() && !(isNewPress(gunWeapon) && stopsForShot(player, gunWeapon))) return;

		// ignore the actions since this event is for right click interactions with entity

		SelectiveFire selectiveFire = gunWeapon.getCurrentSelectiveFire();

		if (selectiveFire == SelectiveFire.AUTO) {
			shootFullAuto(gunWeapon, player, item, false);
		} else {
			shootOtherModes(gunWeapon, player, false);
		}
	}

	/**
	 * Package-private so a test can stub it: {@code NpcSupport} can't be mocked without Citizens on the classpath.
	 */
	boolean isNpc(Entity entity) {
		return NpcSupport.isNpc(entity);
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void onEntityDamage(EntityDamageByEntityEvent event) {
		if (!(event.getDamager() instanceof Player player)) return;

		// Drain the per-action pendingDamage sets first, regardless of which guard returns below.
		// MeleeAction adds its target UUID before calling target.damage(...) inside the raytracer's
		// impactHandler; the inner re-fired event then short-circuits at the raytracer flag check
		// without ever reaching a removal call below, leaving the UUID stranded in the static set
		// and consuming the next legitimate hit on that entity. Removing here ensures the sets
		// always drain in lock-step with the inner event they were added for.
		UUID    targetUuid         = event.getEntity().getUniqueId();
		boolean wasMeleeRefire     = MeleeAction.pendingDamage.remove(targetUuid);
		boolean wasThrowableRefire = ThrowableAction.pendingDamage.remove(targetUuid);
		boolean wasIncendRefire    = IncendiaryAction.pendingDamage.remove(targetUuid);

		// Allow damage that was applied programmatically by the unified raytracer (gun hitscan,
		// stepped slow projectiles, etc.). Without this guard the raytracer's living.damage(...)
		// call would be cancelled below as if it were a vanilla fist punch with a gun in hand.
		if (WeaponRaytracer.isRaytraceDamageInProgress()) return;

		// Same allowance for damage applied programmatically by MeleeAction / ThrowableAction /
		// IncendiaryAction themselves outside the raytracer flag window.
		if (wasMeleeRefire || wasThrowableRefire || wasIncendRefire) return;

		// a click box whose plugin already used the click
		boolean clickBox = InteractionEntity.matches(event.getEntity());
		if (clickBox && event.isCancelled()) return;

		ItemStack item = player.getInventory().getItemInMainHand();
		if (!weaponService.isWeapon(item)) return;

		// For melee weapons: cancel the vanilla attack and trigger MeleeAction directly.
		// When the player clicks on an entity the client sends an attack-entity packet, which
		// fires EntityDamageByEntityEvent but does NOT always fire PlayerInteractEvent.
		// Running MeleeAction here ensures damage is applied regardless of which events arrive.
		// tryClaimMeleeSwing prevents double-damage when the companion PlayerInteractEvent also
		// fires for the same click (see MELEE_DEDUP_WINDOW_MS).
		Weapon weapon = weaponService.validateAndGetWeapon(player, item);
		if (weapon instanceof MeleeWeapon melee) {
			event.setCancelled(true);
			if (tryClaimMeleeSwing(melee.getUuid())) {
				boolean hit = new MeleeAction(melee, raytracer, meleeCooldowns, effectRunner, weaponService).activate(player);
				if (hit) melee.applyOnHitDurability(player, player.getInventory().getHeldItemSlot());
			}
			if (clickBox) handleClickBoxSwing(player);
			return;
		}

		// cancel the default Minecraft attack damage for all other weapon types.
		event.setCancelled(true);

		// BZ-EV-37: this is the click itself for a left_click gun - since 1.19.2 Spigot raises no LEFT_CLICK_AIR for the
		// arm swing at somebody in reach. ENTITY_ATTACK only: thorns on the holder's armour names him as damager too.
		boolean leftClickShot = weapon instanceof GunWeapon && isLeftClickTrigger(weapon) &&
		                        event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK &&
		                        isClickable(player, event.getEntity());

		if (clickBox || leftClickShot) handleClickBoxSwing(player);
	}

	/** A click only reaches what the player looks at; damage another plugin deals in their name can be anywhere. */
	private static boolean isClickable(Player player, Entity target) {
		Location    eye  = player.getEyeLocation();
		BoundingBox body = target.getBoundingBox().clone().expand(CLICK_SLACK);
		return body.contains(eye.toVector()) || body.rayTrace(eye.toVector(), eye.getDirection(), CLICK_REACH) != null;
	}

	/**
	 * A right click on an Interaction entity is used up on the client: unlike at any other entity, no USE_ITEM follows
	 * it. That packet's {@code RIGHT_CLICK_AIR} is what throws a grenade, sprays a flamethrower or scopes a left_click
	 * gun, so the click is handled as that event here. Does nothing for any other entity, nor for the off hand.
	 */
	private void handleClickBoxUse(PlayerInteractEntityEvent event, ItemStack item) {
		if (event.getHand() != EquipmentSlot.HAND || !InteractionEntity.matches(event.getRightClicked())) return;

		onPlayerInteract(new PlayerInteractEvent(event.getPlayer(), Action.RIGHT_CLICK_AIR, item, null, BlockFace.SELF,
		                                         EquipmentSlot.HAND));
	}

	/**
	 * The client may send no arm swing for a left click on an Interaction entity, and the server may raise no
	 * {@code LEFT_CLICK_AIR} for the swing at any other one (BZ-EV-37), the event that fires a left_click gun and
	 * toggles every other weapon's scope. So the click is handled as that event here. If it does follow, it must not
	 * act again: the fire-rate lock drops a second shot, {@link #tryClaimMeleeSwing} a second melee swing and
	 * {@link #isClickBoxSwing} a second scope toggle.
	 */
	private void handleClickBoxSwing(Player player) {
		// read again: a melee hit may just have worn the item out
		ItemStack item = player.getInventory().getItemInMainHand();

		// an unused mark of the click before must not swallow this one
		lastClickBoxMs.remove(player.getUniqueId());
		onPlayerInteract(new PlayerInteractEvent(player, Action.LEFT_CLICK_AIR, item, null, BlockFace.SELF,
		                                         EquipmentSlot.HAND));
		lastClickBoxMs.put(player.getUniqueId(), System.currentTimeMillis());
	}

	/**
	 * Whether a {@code LEFT_CLICK_AIR} is only the arm swing of a click {@link #handleClickBoxSwing} already handled:
	 * the first one within {@link #MELEE_DEDUP_WINDOW_MS} of it. Uses the mark up, since one click has one swing.
	 */
	private boolean isClickBoxSwing(Player player) {
		Long last = lastClickBoxMs.remove(player.getUniqueId());
		return last != null && System.currentTimeMillis() - last < MELEE_DEDUP_WINDOW_MS;
	}

	/**
	 * Exact trigger release: whether the use a press counted on ({@code useStarts}) really starts is only settled once
	 * every listener has run - a plugin after Bartizan may deny it, or the press may have put the material on a
	 * cooldown. If it doesn't, the hold goes back to the repeats (on Paper, a denied client resyncs onto them) rather
	 * than reading the missing use state as a release on the next tick.
	 */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onUseDecided(PlayerInteractEvent event) {
		WeaponData hold = pendingUse;
		pendingUse = null;
		if (hold == null) return;

		ItemStack item = event.getItem();
		if (event.useItemInHand() == Event.Result.DENY || item != null && event.getPlayer().hasCooldown(item.getType())) {
			hold.sawUse = false;
		}
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		repeatClients.remove(event.getPlayer().getUniqueId());
		lastClickBoxMs.remove(event.getPlayer().getUniqueId());
	}

	/**
	 * Guard for exact trigger release: a gun's use state never finishes on its own (20,000,000 ticks), but a gun must
	 * never be eaten even if it did.
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onItemConsume(PlayerItemConsumeEvent event) {
		Weapon weapon = weaponService.getWeaponTemplate(weaponService.getHeldWeaponName(event.getItem()));
		if (weapon instanceof GunWeapon) event.setCancelled(true);
	}

	@EventHandler
	public void onWeaponHeld(PlayerItemHeldEvent event) {
		Player player = event.getPlayer();

		// previous slot: run cleanup + ON_HOLSTER when it held a weapon
		ItemStack previousItem   = player.getInventory().getItem(event.getPreviousSlot());
		Weapon    previousWeapon = weaponService.validateAndGetWeapon(player, previousItem);

		if (previousWeapon != null) holster(player, previousWeapon);

		// new slot: ON_EQUIP when it holds a weapon
		ItemStack newItem   = player.getInventory().getItem(event.getNewSlot());
		Weapon    newWeapon = weaponService.validateAndGetWeapon(player, newItem);

		if (newWeapon != null) equip(player, newWeapon);
	}

	/**
	 * The F key moves a weapon into or out of the main hand without a {@link PlayerItemHeldEvent}, so it gets the
	 * same holster/equip handling here - without it an F swap skipped {@code Information.Equip_Delay} (BZ-EV-15).
	 * MONITOR + ignoreCancelled: a swap that {@code WeaponSelectiveFireChangeListener} cancels (selective-fire
	 * change, spyglass fire, {@code Cancel.Swap_Hands}) moves nothing.
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onSwapHands(PlayerSwapHandItemsEvent event) {
		Player player = event.getPlayer();

		// getOffHandItem() is the item leaving the main hand, getMainHandItem() the one entering it
		Weapon outgoing = weaponService.validateAndGetWeapon(player, event.getOffHandItem());
		if (outgoing != null) holster(player, outgoing);

		Weapon incoming = weaponService.validateAndGetWeapon(player, event.getMainHandItem());
		if (incoming != null) equip(player, incoming);
	}

	/**
	 * An inventory click or drag can move a scoped weapon out of the main hand without a held-slot change or an F
	 * swap (BZ-EV-09), which left it scoped and the player slowed. Opening the inventory to click at all is the
	 * scope-out point: MONITOR runs before the click is applied, so the main hand still holds the weapon here, and
	 * {@code unScope(player, false)} is a no-op for an unscoped one.
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onInventoryClick(InventoryClickEvent event) {
		unScopeMainHand(event);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onInventoryDrag(InventoryDragEvent event) {
		unScopeMainHand(event);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onInventoryOpen(InventoryOpenEvent event) {
		if (event.getPlayer() instanceof Player player) cancelCharge(player);
	}

	/**
	 * LOWEST: {@code WeaponQuitCleanupListener} clears the held weapon's state on death too, but another plugin may
	 * have emptied the hand by then.
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPlayerDeath(PlayerDeathEvent event) {
		cancelCharge(event.getEntity());
	}

	/**
	 * Ends the held weapon's charge without a shot (BZ-FA-31): neither a client with a screen open nor a dead one
	 * repeats the right-click, which read as letting go and fired. The hold itself stays until its repeats have
	 * stopped, so the next charge needs a fresh press.
	 */
	private void cancelCharge(Player player) {
		Weapon weapon = weaponService.validateAndGetWeapon(player, player.getInventory().getItemInMainHand());
		if (weapon == null) return;

		ChargeController charge = charges.get(weapon.getUuid());
		if (charge != null) charge.cancel();
	}

	private void unScopeMainHand(InventoryInteractEvent event) {
		if (!(event.getWhoClicked() instanceof Player player)) return;

		Weapon weapon = weaponService.validateAndGetWeapon(player, player.getInventory().getItemInMainHand());
		if (weapon != null) weapon.unScope(player, false);
	}

	/**
	 * Ends the zoom once {@code weapon} is no longer in the main hand (BZ-EV-39): {@code /clear} or another plugin takes
	 * it without any event, and the zoom's SLOWNESS never runs out by itself. {@code SpyglassScopeTask} does the same
	 * for a spyglass scope.
	 */
	private void watchZoom(Player player, Weapon weapon) {
		UUID playerUuid = player.getUniqueId();

		// a further zoom step: already watched
		if (zoomed.put(playerUuid, weapon) == weapon) return;

		everyTick(() -> {
			if (weapon.getScopeData().isScoped() &&
			    weaponService.getHeldHand(player, weapon.getUuid()) == EquipmentSlot.HAND) return true;

			// a no-op when the zoom ended any other way
			weapon.unScope(player, false);
			zoomed.remove(playerUuid, weapon);
			return false;
		});
	}

	/**
	 * A weapon left the main hand: cleanup + ON_HOLSTER.
	 */
	private void holster(Player player, Weapon previousWeapon) {
		// unscoped for any weapon type. bypass=false: only a scope/reload SLOWNESS this plugin applied
		// (scope() sets scoped=true) is removed - never a flashbang's or another plugin's SLOWNESS on an unscoped
		// weapon, which a single F press would otherwise strip since BZ-EV-15 routed F through here
		previousWeapon.unScope(player, false);

		clearWeaponState(player, previousWeapon);

		EffectContext holsterCtx = EffectContext.builder().weapon(previousWeapon).source(player).build();
		effectRunner.run(previousWeapon, EffectHook.ON_HOLSTER, holsterCtx);
	}

	/**
	 * A weapon entered the main hand: ON_EQUIP + the {@code Information.Equip_Delay} gate.
	 */
	private void equip(Player player, Weapon newWeapon) {
		EffectContext equipCtx = EffectContext.builder().weapon(newWeapon).source(player).build();
		effectRunner.run(newWeapon, EffectHook.ON_EQUIP, equipCtx);

		// Information.Equip_Delay: seed the dedicated gate — isPressGated (firing) and the scope-toggle branch
		// in onPlayerInteract both consult it via isEquipDelayActive.
		HandlingData handling = newWeapon.getHandlingData();
		if (handling != null && handling.getEquipDelay() > 0) {
			equipDelayUntil.put(pressKey(newWeapon, player),
			                   System.currentTimeMillis() + handling.getEquipDelay() * MILLIS_PER_TICK);
		}
	}

	/**
	 * Drops {@code weapon}'s entry from the per-weapon tracking maps (all but {@code meleeCooldowns}, the
	 * {@code Melee.Cooldown} gate itself), stopping any live
	 * {@link FullAutoTask}/{@link RepeatingTimer} it finds along the way. Shared by {@link #holster} (a hotbar
	 * or F swap) and {@code WeaponQuitCleanupListener} (bug docket BZ-EV-01) — without this on quit, a player
	 * who disconnects mid-AUTO-fire or mid-throwable-charge leaves the task running and calling Bukkit
	 * {@code Player} APIs against an offline {@code Player} until its own watchdog times out.
	 */
	public void clearWeaponState(Player player, @Nullable Weapon weapon) {
		if (weapon == null) return;

		UUID weaponUuid = pressKey(weapon, player);
		effectRunner.getSounds().handsFree(player);

		// drop the equip-delay gate and held-trigger gate so the next selection of this weapon starts on a clean
		// trigger (applies to both gun and incendiary weapons, all of which share these maps). The fire-rate lock
		// stays: clearing it let a flick to another slot and back skip the wait between two shots (BZ-FA-16)
		equipDelayUntil.remove(weaponUuid);
		pressHoldState.remove(weaponUuid);
		leftClickShots.remove(weaponUuid);
		lastFireClick.remove(weaponUuid);

		// drop the melee dedup timestamp. meleeCooldowns stays: it is the Melee.Cooldown gate itself, and clearing
		// it here let a hotbar or F swap skip the cooldown (BZ-EV-01 review); a stale entry only gates the same
		// weapon's next swing for at most its Cooldown ticks
		lastMeleeSwingMs.remove(weaponUuid);

		if (weapon instanceof GunWeapon) {
			// cancel any active auto fire — removed here rather than left to FullAutoTask#stop's own onCancel
			// callback, so this map is guaranteed clear the moment this method returns
			FullAutoTask autoTask = autoTasks.remove(weaponUuid);
			if (autoTask != null) {
				autoTask.stop();
			}
		}

		// cancel active incendiary / biological tasks
		RepeatingTimer activeTask = activeTasks.remove(weaponUuid);
		if (activeTask != null) {
			activeTask.stop();
		}

		// drop any running charge so it dies with the swap
		charges.remove(weaponUuid);
		continuousFire.remove(weaponUuid);
	}

	/**
	 * Records that a melee swing for {@code weaponUuid} is being processed and reports whether the caller should
	 * actually fire it. Returns {@code false} if a swing for this weapon was already claimed within the
	 * {@link #MELEE_DEDUP_WINDOW_MS} window — that is the second half of the same left-click being delivered via the
	 * companion {@link PlayerInteractEvent}/{@link EntityDamageByEntityEvent}, and we must not fire it twice.
	 */
	private boolean tryClaimMeleeSwing(UUID weaponUuid) {
		long now  = System.currentTimeMillis();
		Long last = lastMeleeSwingMs.get(weaponUuid);
		if (last != null && now - last < MELEE_DEDUP_WINDOW_MS) {
			return false;
		}
		lastMeleeSwingMs.put(weaponUuid, now);
		return true;
	}

	private void handleNonGunInteract(PlayerInteractEvent event, Player player, Weapon weapon, boolean leftClick,
	                                  boolean rightClick) {
		event.setUseInteractedBlock(Event.Result.DENY);
		event.setUseItemInHand(Event.Result.DENY);

		// block all actions while reloading
		if (weapon.isReloading()) return;

		if (weapon instanceof ThrowableWeapon throwable) {
			if (rightClick) handleThrowablePress(throwable, player);
		} else if (weapon instanceof MeleeWeapon melee) {
			if (leftClick) {
				if (tryClaimMeleeSwing(melee.getUuid())) {
					boolean hit = new MeleeAction(melee, raytracer, meleeCooldowns, effectRunner, weaponService).activate(player);
					if (hit) melee.applyOnHitDurability(player, player.getInventory().getHeldItemSlot());
				}
			}
		} else if (weapon instanceof IncendiaryWeapon incendiary) {
			if (!rightClick) return;

			IncendiaryAction action = new IncendiaryAction(plugin, weaponService, incendiary, raytracer, fireRegistry,
			                                               effectRunner);

			SelectiveFire mode = incendiary.getCurrentSelectiveFire();
			if (mode == SelectiveFire.AUTO) {
				handleIncendiaryAuto(incendiary, action, player);
			} else {
				handleIncendiaryPress(incendiary, action, player);
			}
		} else if (weapon instanceof BiologicalWeapon biological) {
			if (rightClick) handleBiologicalCharge(biological, player);
		} else if (weapon instanceof BeamWeapon beam) {
			if (rightClick) handleBeamCharge(beam, player);
		}
	}

	/**
	 * Charge-then-release trigger for beam weapons — mirrors {@link #handleBiologicalCharge}. The charge-preview
	 * draw ({@link BeamAction#previewTick}) is wired in as the {@link ChargeController}'s
	 * {@link ChargeController.TickListener}, so it lives and dies with the same charge timer instead of a second
	 * one this listener would have to remember to stop.
	 */
	private void handleBeamCharge(BeamWeapon weapon, Player player) {
		BeamAction       action     = new BeamAction(plugin, weapon, raytracer, weaponService, effectRunner,
		                                             blockDamageManager);
		ChargeController controller = new ChargeController(plugin, weapon, weapon.getCharge(), effectRunner,
		                                                   activeTasks, level -> action.fire(player, level),
		                                                   action::previewTick);

		handleChargeHold(weapon, player, controller);
	}

	/**
	 * Charge-then-release trigger for biological weapons — wires a {@link ChargeController} up to
	 * {@link BiologicalAction#fire(Player, int)} and hands it to the category-agnostic {@link #handleChargeHold}.
	 * The empty-magazine gate runs only on the press that would actually start a charge (mirrors the old
	 * {@code BiologicalAction#start}, which only ran on the same press).
	 */
	private void handleBiologicalCharge(BiologicalWeapon weapon, Player player) {
		BiologicalAction action     = new BiologicalAction(weapon, raytracer, effectRunner, statusService,
		                                                   weaponService);
		ChargeController controller = new ChargeController(plugin, weapon, weapon.getBiologicalData().getCharge(),
		                                                   effectRunner, activeTasks, level -> action.fire(player, level));

		handleChargeHold(weapon, player, controller);
	}

	/**
	 * Broken/empty-magazine gate shared by the biological and beam charge-then-release triggers — both only touch
	 * {@link Weapon} members, so one helper covers both weapon categories.
	 */
	private boolean startCharge(Weapon weapon, Player player, ChargeController controller) {
		// worn out: refused like a broken gun (BZ-FA-06 - On_Shot now wears biological weapons down)
		if (weapon.isBroken() || weapon.getAmmunitionData() != null && weapon.isMagazineEmpty()) {
			EmptyMagSoundGate.play(plugin, player, weapon, effectRunner);
			return false;
		}
		return controller.start(player);
	}

	/**
	 * Category-agnostic charge-then-release trigger for weapons whose fire action is a charge-and-release cycle
	 * (biological now; beam at gate {@code HC}). The first RMB press starts {@code controller}; subsequent RMB presses
	 * (Spigot fires them while RMB is held) refresh the hold. Once more than {@link #PRESS_RELEASE_TICKS} ticks pass
	 * without one, the player has released RMB and the controller is released - at the level reached
	 * {@link #TRIGGER_REPEAT_TICKS} ticks after the last press, the longest RMB can have been down: counted up to the
	 * release check, a tap with a weapon that charges fast fired a level too high (BZ-FA-32).
	 */
	private void handleChargeHold(Weapon weapon, Player player, ChargeController controller) {
		UUID weaponUuid = weapon.getUuid();

		AtomicReference<WeaponData> existing = continuousFire.get(weaponUuid);
		if (existing != null) {
			existing.get().refresh();
			charges.get(weaponUuid).setHeld(true);
			return;
		}

		// Information.Equip_Delay gates a charge start like every other first press (BZ-EV-17)
		if (isEquipDelayActive(weaponUuid)) return;

		if (!startCharge(weapon, player, controller)) return;

		WeaponData                  hold = new WeaponData();
		AtomicReference<WeaponData> ref  = new AtomicReference<>(hold);
		continuousFire.put(weaponUuid, ref);

		charges.put(weaponUuid, controller);

		// Main thread: the release raytraces — getNearbyEntities is main-thread only.
		everyTick(() -> {
			// cleared by a swap/quit: the charge died with it
			if (continuousFire.get(weaponUuid) != ref) return false;
			if (hold.stillHeld(PRESS_RELEASE_TICKS)) {
				// the next repeat is due by now: no more levels unless it still comes
				if (hold.idleTicks >= TRIGGER_REPEAT_TICKS) controller.setHeld(false);
				return true;
			}

			continuousFire.remove(weaponUuid, ref);
			charges.remove(weaponUuid);
			controller.release(player);
			return false;
		});
	}

	/**
	 * Single-press trigger for throwable weapons. Mirrors {@link #shootOtherModes(GunWeapon, Player)} and
	 * {@link #handleIncendiaryPress}: one throw per RMB press, gated by the same per-weapon held-trigger watchdog plus
	 * the cooldown gate. Throwables don't expose a configured per-shot cooldown, so the lock window is always
	 * {@link #MIN_PRESS_LOCK_TICKS} — without this gate, holding RMB on a grenade chain-fires throws every time Spigot
	 * resends a held-RMB PlayerInteractEvent.
	 */
	private void handleThrowablePress(ThrowableWeapon weapon, Player player) {
		UUID weaponUuid = pressKey(weapon, player);

		if (isPressGated(weaponUuid)) return;

		engagePressHoldWatchdog(weaponUuid, MIN_PRESS_LOCK_TICKS);

		new ThrowableAction(plugin, weapon, fireRegistry, effectRunner, weaponService).activate(player);
	}

	/**
	 * SINGLE/BURST press-lock trigger for incendiary weapons. Mirrors {@link #shootOtherModes(GunWeapon, Player)}: one
	 * cone burst per RMB press, gated by the same per-weapon held-trigger watchdog plus the cooldown gate. The lock
	 * window is the larger of the incendiary's tick rate and {@link #MIN_PRESS_LOCK_TICKS}.
	 */
	private void handleIncendiaryPress(IncendiaryWeapon weapon, IncendiaryAction action, Player player) {
		UUID weaponUuid = weapon.getUuid();

		if (isPressGated(weaponUuid)) return;

		long lockTicks = Math.max(weapon.getIncendiaryData().getTickRate(), MIN_PRESS_LOCK_TICKS);
		engagePressHoldWatchdog(weaponUuid, lockTicks);

		action.fireOnce(player);
	}

	/**
	 * AUTO-mode trigger for incendiary weapons: the first spray fires in the press, then one per-tick loop owns both
	 * the release check - the AUTO gun's, at most {@link #TRIGGER_REPEAT_TICKS} ticks past the last repeat - and the
	 * {@link IncendiaryAction#fireOnce(Player)} cadence, so a spray can never land on a tick the hold has already
	 * lapsed on.
	 */
	private void handleIncendiaryAuto(IncendiaryWeapon weapon, IncendiaryAction action, Player player) {
		UUID weaponUuid = weapon.getUuid();

		EmptyMagSoundGate.refresh(weaponUuid);

		AtomicReference<WeaponData> existing = continuousFire.get(weaponUuid);
		if (existing != null) {
			// already running — a repeat of the held trigger
			existing.get().refresh();
			return;
		}

		// Empty or broken: nothing to loop over. Information.Equip_Delay gates the first spray like every other
		// first press (BZ-EV-17).
		if (isEquipDelayActive(weaponUuid) || !action.fireOnce(player)) return;

		WeaponData                  hold = new WeaponData();
		AtomicReference<WeaponData> ref  = new AtomicReference<>(hold);
		continuousFire.put(weaponUuid, ref);

		// The loop sprays Tick_Rate + 1 ticks after the press, then every Tick_Rate - the cadence the old
		// RepeatingTimer spray loop had (it skipped its first scheduled run).
		int   tickRate   = Math.max(1, weapon.getIncendiaryData().getTickRate());
		int[] untilSpray = {tickRate + 1};
		everyTick(() -> {
			// cleared by a swap/quit
			if (continuousFire.get(weaponUuid) != ref) return false;

			if (hold.stillHeld(TRIGGER_REPEAT_TICKS)) {
				if (--untilSpray[0] > 0) return true;

				untilSpray[0] = tickRate;
				if (action.fireOnce(player)) return true;
			}

			// released, or empty/broken mid-spray
			continuousFire.remove(weaponUuid, ref);
			return false;
		});
	}

	/**
	 * SINGLE/BURST press gate. Returns {@code true} if the current RMB event should be dropped — either because the
	 * held-trigger check is still tracking RMB-held state from a prior shot (in which case the hold is refreshed so
	 * the check knows RMB is still down), or because the per-shot cooldown has not expired yet. Returns
	 * {@code false} if the press is genuine and the caller should fire — in which case the caller MUST follow up with
	 * {@link #engagePressHoldWatchdog} so the next held-RMB event is correctly suppressed.
	 */
	private boolean isPressGated(UUID weaponUuid) {
		AtomicReference<WeaponData> held = pressHoldState.get(weaponUuid);
		if (held != null) {
			// already in hold state — a repeat of the held trigger
			held.get().refresh();
			EmptyMagSoundGate.refresh(weaponUuid);
			return true;
		}

		// cooldown gate (rapid release-and-press faster than the weapon's natural fire rate) - shared with
		// GunFireDispatcher's scoped F fire path (weapons-roadmap.md gate HP review) - plus Information.Equip_Delay
		// so a fresh equip can't skip its own delay window on the first press.
		return GunFireDispatcher.isLocked(weaponUuid) || isEquipDelayActive(weaponUuid);
	}

	/**
	 * {@code Information.Equip_Delay}: {@code true} while a recently-equipped weapon's delay window (seeded in
	 * {@link #equip}) hasn't elapsed yet. Read-only — unlike {@link #isPressGated(UUID)} this never mutates
	 * {@link #pressHoldState}, so it is safe to call from the scope-toggle branch without side effects. Backed by
	 * its own {@link #equipDelayUntil} map, not {@link GunFireDispatcher}'s shared fire-rate gate — see that field's
	 * javadoc.
	 */
	private boolean isEquipDelayActive(UUID weaponUuid) {
		return isLockActive(equipDelayUntil, weaponUuid);
	}

	private boolean isLockActive(Map<UUID, Long> lockMap, UUID weaponUuid) {
		Long lockedUntil = lockMap.get(weaponUuid);
		return lockedUntil != null && System.currentTimeMillis() < lockedUntil;
	}

	/**
	 * Key for the per-weapon press/equip gates. Every throwable of a type carries one deterministic uuid across all
	 * players (WeaponService#mintUuid, so the items stack) - keyed by that alone, one player's throw would press-lock
	 * every other player holding that type (BZ-WM-06), so a throwable's key also folds in the player.
	 */
	public static UUID pressKey(Weapon weapon, Player player) {
		UUID weaponUuid = weapon.getUuid();
		if (!(weapon instanceof ThrowableWeapon)) return weaponUuid;

		UUID playerUuid = player.getUniqueId();
		return new UUID(weaponUuid.getMostSignificantBits() ^ playerUuid.getMostSignificantBits(),
		                weaponUuid.getLeastSignificantBits() ^ playerUuid.getLeastSignificantBits());
	}

	/** Whether the trigger was up before this click. A held button sends a click every few ticks. */
	private boolean isNewPress(GunWeapon weapon) {
		Long last = lastFireClick.put(weapon.getUuid(), ServerTick.now());
		return last == null || ServerTick.now() - last > PRESS_RELEASE_TICKS;
	}

	/** A gun that loads round by round stops for a shot as soon as one round is in it, but only if it really can shoot. */
	private static boolean stopsForShot(Player player, GunWeapon weapon) {
		ReloadData reload = weapon.getReloadData();
		if (reload == null || reload.getType() == ReloadType.INSTANT) return false;
		if (!GunFireDispatcher.isReady(weapon) || CircumstanceRules.firstDenied(player, weapon) != null) return false;

		weapon.stopReloading();
		return true;
	}

	private boolean isLeftClickTrigger(Weapon weapon) {
		HandlingData handling = weapon.getHandlingData();
		return handling != null && handling.getTrigger() == HandlingData.Trigger.LEFT_CLICK;
	}

	/**
	 * Whether a left click is only the button still held down since the gun's last shot (BZ-EV-38). A held left button
	 * sends nothing in the air or at an entity, so a click there is always a new one. On a block the client starts the
	 * block afresh every now and then (the item changed with the shot, the block broke on its side, creative mode), but
	 * it also swings the arm on every tick, while a click leaves the arm at rest in between. So on a block it is the
	 * same press as long as the swings since the shot fill the time since the shot. {@code LEFT_CLICK_AIR} is checked
	 * too once a block was involved: the server's ray can miss the block the client still digs at.
	 * // ponytail: takes a client tick as 50 ms - under a slowed /tick rate a held button reads as released
	 */
	private boolean isLeftStillDown(UUID weaponUuid, boolean onBlock) {
		LeftClickShot shot = leftClickShots.get(weaponUuid);
		if (shot == null || !onBlock && !shot.onBlock) return false;

		return System.currentTimeMillis() - shot.firedAt - shot.swings * MILLIS_PER_TICK < LEFT_RELEASE_MS;
	}

	/**
	 * {@code Information.Cancel.Break_Blocks} (default {@code true} — today's behaviour before gate {@code HE}).
	 */
	private boolean cancelsBreakBlocks(Player player) {
		ItemStack item = player.getInventory().getItemInMainHand();
		if (!weaponService.isWeapon(item)) return false;

		Weapon weapon = weaponService.validateAndGetWeapon(player, item);
		if (weapon == null) return false;

		HandlingData handling = weapon.getHandlingData();
		return handling == null || handling.getCancel().breakBlocks();
	}

	private void fireDeny(Weapon weapon, Player player, String reasonKey) {
		EffectContext ctx = EffectContext.builder().weapon(weapon).source(player).denyReason(reasonKey).build();
		effectRunner.run(weapon, EffectHook.ON_DENY, ctx);
	}

	/**
	 * Records the per-shot cooldown deadline and starts the held-trigger release check for the given weapon. Must be
	 * called immediately after a SINGLE/BURST shot fires. The check runs every tick and clears the weapon's entry once
	 * more than {@link #PRESS_RELEASE_TICKS} ticks pass without a repeat — the player has released RMB and the trigger
	 * is re-armed for the next press. Until the entry is cleared, {@link #isPressGated(UUID)} will continue to drop
	 * incoming events for this weapon.
	 */
	private void engagePressHoldWatchdog(UUID weaponUuid, long lockTicks) {
		engagePressHoldWatchdog(weaponUuid, lockTicks, null, false);
	}

	/**
	 * {@link #engagePressHoldWatchdog(UUID, long)} for a gun: remembers the held trigger, so one press is one shot. A
	 * left_click gun gets the lock only: its clicks are no repeats of a held button, and counting them as such let quick
	 * clicking fire just once (BZ-EV-38). The same for a player whose button the server cannot see; only a refused press
	 * ({@code lockTicks > 0}) is remembered for them, else a held button repeats the refusal all the time.
	 */
	private void engageGunGate(GunWeapon weapon, Player player, long lockTicks, boolean useStarts) {
		UUID   weaponUuid = weapon.getUuid();
		Player exactUser  = exactUser(weapon, player);

		if (isLeftClickTrigger(weapon)) {
			if (lockTicks > 0) GunFireDispatcher.lock(weaponUuid, lockTicks);
			leftClickShots.put(weaponUuid, new LeftClickShot());
			return;
		}
		if (exactUser == null && lockTicks == 0) return;

		engagePressHoldWatchdog(weaponUuid, lockTicks, exactUser, useStarts);
	}

	/**
	 * {@link #engagePressHoldWatchdog(UUID, long)} for a gun whose trigger is tracked through the vanilla use state
	 * ({@code exactUser}): the trigger re-arms on the first tick after right-click is released. {@code useStarts}:
	 * the press itself starts that use state (see {@link WeaponData#WeaponData(boolean)}).
	 */
	private void engagePressHoldWatchdog(UUID weaponUuid, long lockTicks, @Nullable Player exactUser,
	                                     boolean useStarts) {
		if (lockTicks > 0) GunFireDispatcher.lock(weaponUuid, lockTicks);

		WeaponData                  hold = new WeaponData(useStarts);
		AtomicReference<WeaponData> ref  = new AtomicReference<>(hold);
		pressHoldState.put(weaponUuid, ref);
		if (useStarts) pendingUse = hold;

		// Main thread, like every hold check here: WeaponData is plain state the interact handler also writes
		// (BZ-EV-02).
		everyTick(() -> {
			// cleared by a swap/quit, or re-engaged by a newer press: that press owns the entry now
			if (pressHoldState.get(weaponUuid) != ref) return false;
			if (hold.stillHeld(exactUser, PRESS_RELEASE_TICKS)) return true;

			pressHoldState.remove(weaponUuid, ref);
			return false;
		});
	}

	/**
	 * Runs {@code body} on the main thread once per tick, from the tick after the press on, until it returns
	 * {@code false}. A plain Keystone {@link Timer} rather than a {@code RepeatingTimer}, which skips its first
	 * scheduled run - every hold check here counts that first tick.
	 */
	private void everyTick(BooleanSupplier body) {
		new Timer(plugin, 1L, 1L) {
			@Override
			public void run() {
				if (!body.getAsBoolean()) stop();
			}
		}.start(false);
	}

	/**
	 * Press-locked SINGLE/BURST trigger.
	 *
	 * <p>Spigot fires {@link PlayerInteractEvent} repeatedly while the client holds RMB on a weapon item — there is no
	 * first-class "edge press" signal. To make SINGLE/BURST behave as one-shot-per-press despite this, we run a
	 * per-tick release check ({@link #engagePressHoldWatchdog}) that drops every event arriving while a previous
	 * trigger pull is still "held". It only clears its entry once the held-RMB packet stream has stopped (the
	 * {@link #PRESS_RELEASE_TICKS} idle window), at which point the trigger is re-armed for the next genuine press.
	 *
	 * <p>That only works where the server sees the button go up. For every other player - an old version, ViaVersion,
	 * Bedrock - a held button and quick clicks look the same, so there every click packet is a click. Quick clicking then
	 * reaches the real speed of the gun, and a held button fires a single-shot gun again and again (owner, 2026-12-29).
	 *
	 * <p>How fast a gun may fire is the business of the fire clock alone ({@link GunFireDispatcher#tryFire}).
	 */
	private void shootOtherModes(GunWeapon weapon, Player player, boolean useStarts) {
		UUID weaponUuid = weapon.getUuid();

		if (isPressGated(weaponUuid)) return;

		// Shoot.Circumstance: evaluated once per genuine press. Engage the same held-trigger watchdog on a denial
		// so a held RMB doesn't re-fire ON_DENY every tick until release — matches the "once per press" contract.
		HandlingData.Circumstance denied = CircumstanceRules.firstDenied(player, weapon);
		if (denied != null) {
			engageGunGate(weapon, player, MIN_PRESS_LOCK_TICKS, useStarts);
			fireDeny(weapon, player, denied.key());
			return;
		}

		// Too soon for this gun. Not remembered as a held trigger, so the next click counts again.
		if (!GunFireDispatcher.tryFire(weapon, 1)) return;

		engageGunGate(weapon, player, 0, useStarts);
		shoot(player, weapon);
	}

	/**
	 * AUTO trigger. The press fires the first round synchronously and starts a {@link FullAutoTask}; every repeat of
	 * the held trigger after that only refreshes the hold. The task itself asks whether the trigger is still held on
	 * every tick, before firing - more than {@link #TRIGGER_REPEAT_TICKS} ticks since the last repeat ends it - so the
	 * release bound no longer depends on the weapon's cooldown, and a steady hold never cancels itself mid-burst.
	 */
	private void shootFullAuto(GunWeapon weapon, Player player, ItemStack item, boolean useStarts) {
		UUID weaponUuid = weapon.getUuid();
		if (!autoTasks.containsKey(weaponUuid)) {
			// Information.Equip_Delay / Shoot.Circumstance: only checked on the press that would start a fresh
			// burst. Gated by the same press-hold check shootOtherModes uses, so a denial doesn't re-fire ON_DENY on
			// every repeated PlayerInteractEvent Spigot sends while RMB stays held — the entry only clears once RMB
			// has actually been released.
			if (isPressGated(weaponUuid)) return;

			HandlingData.Circumstance denied = CircumstanceRules.firstDenied(player, weapon);
			if (denied != null) {
				engageGunGate(weapon, player, MIN_PRESS_LOCK_TICKS, useStarts);
				fireDeny(weapon, player, denied.key());
				return;
			}

			Player     exactUser = exactUser(weapon, player);
			WeaponData hold      = new WeaponData(useStarts);
			continuousFire.put(weaponUuid, new AtomicReference<>(hold));
			if (useStarts) pendingUse = hold;

			// every way the burst ends - release, reload, circumstance, swap/quit - runs through here
			var autoTask = new FullAutoTask(plugin, weaponService, weapon, raytracer, player, item,
			                                () -> hold.stillHeld(exactUser, TRIGGER_REPEAT_TICKS), () -> {
				autoTasks.remove(weaponUuid);
				continuousFire.remove(weaponUuid);
			}, effectRunner);

			autoTasks.put(weaponUuid, autoTask);

			// Schedule first (so a cancel() from inside run() has a task id to cancel), then fire the first round
			// synchronously.
			autoTask.start(false);
			autoTask.fireFirstRound();
		} else {
			AtomicReference<WeaponData> weaponData = continuousFire.get(weaponUuid);

			if (weaponData != null) {
				weaponData.get().refresh();
				EmptyMagSoundGate.refresh(weaponUuid);
			}
		}
	}

	/**
	 * The first round fires inside the event that pulled the trigger; a BURST's remaining rounds are spaced by the
	 * projectile cooldown. Delegates to {@link GunFireDispatcher} so a trigger click and
	 * {@code WeaponSelectiveFireChangeListener}'s scoped {@code F} fire (weapons-roadmap.md gate {@code HP}) share
	 * the exact same dispatch instead of two copies of it.
	 */
	private void shoot(Player player, GunWeapon weapon) {
		GunFireDispatcher.shoot(plugin, weaponService, weapon, raytracer, effectRunner, player);
	}

	/**
	 * {@code weapon}'s trigger is tracked through {@code player}'s vanilla use state: {@link TriggerRelease#isExact},
	 * and the client follows that state - its version ({@link TriggerRelease#clientFollowsUseState}) and its
	 * behaviour so far ({@link #repeatClients}).
	 */
	private boolean exact(Weapon weapon, Player player) {
		return TriggerRelease.isExact(weapon) && TriggerRelease.clientFollowsUseState(player) &&
		       !repeatClients.contains(player.getUniqueId());
	}

	/**
	 * {@code player} when {@code weapon}'s trigger is tracked through the vanilla use state ({@link #exact}), else
	 * {@code null} - the repeat-only hold.
	 */
	@Nullable
	private Player exactUser(Weapon weapon, Player player) {
		return exact(weapon, player) ? player : null;
	}

	/**
	 * The exact hold as the server can see it: the use state, less the two cases where the server knows it outlives
	 * the button. Nothing ends a use on death, so a gun kept through it (keepInventory) stays "used" until respawn;
	 * and a client with a screen open handles no keys, so it sends no RELEASE_USE_ITEM until the screen closes - of
	 * those screens the server only knows the containers it opened itself. Chat, the player's own inventory and the
	 * pause menu are client-side: a trigger held into one of them fires on until it closes or the magazine runs dry
	 * - nothing resumes a burst after a reload, so unattended fire ends there (migration.md §15).
	 */
	private static boolean usesTrigger(Player player) {
		if (!player.isHandRaised() || player.isDead()) return false;

		// no container open: the 2x2 crafting grid, which CraftInventoryView reports as CREATIVE in creative mode
		InventoryType open = player.getOpenInventory().getType();
		return open == InventoryType.CRAFTING || open == InventoryType.CREATIVE;
	}

	/**
	 * The last shot (or denied press) of a left_click gun, see {@link #isLeftStillDown}.
	 */
	private static class LeftClickShot {

		private final long firedAt = System.currentTimeMillis();
		/**
		 * Arm swings since, the one of the shot's own click included.
		 */
		private int     swings;
		/**
		 * A block was left-clicked with this shot or since.
		 */
		private boolean onBlock;

	}

	/**
	 * One held trigger. Every repeat of it ({@link PlayerInteractEvent} while RMB stays down) calls {@link #refresh};
	 * the loop that owns the hold calls {@link #stillHeld} once per tick. This is how the listener detects RMB release
	 * without a first-class "edge release" signal from Spigot.
	 *
	 * <ul>
	 *   <li>AUTO uses this via {@link #continuousFire} to know when to stop the {@link FullAutoTask}.
	 *   <li>SINGLE/BURST uses this via {@link #pressHoldState} to know when the trigger should be re-armed for the
	 *       next press (the cooldown gate {@link GunFireDispatcher#isLocked} alone is not sufficient — once it
	 *       lapses mid-hold, the next held-RMB event would otherwise fire a second shot).
	 *   <li>Charge-then-release and the AUTO flamethrower use this via {@link #continuousFire} to know when to fire
	 *       the charged shot, or stop spraying.
	 * </ul>
	 */
	private class WeaponData {

		private int     idleTicks;
		private boolean sawUse;

		private WeaponData() {
			this(false);
		}

		/**
		 * @param useStarts the press that pulled the trigger starts the use state itself, right after its event: a
		 * 		tap whose release lands before the first per-tick check then still reads as released there, instead of
		 * 		the use state never being seen and the repeat window running out.
		 */
		private WeaponData(boolean useStarts) {
			this.sawUse = useStarts;
		}

		/**
		 * A repeat of the held trigger arrived.
		 */
		private void refresh() {
			idleTicks = 0;
		}

		/**
		 * Advances this hold by one tick: {@code true} while the last repeat is at most {@code idleWindow} ticks
		 * old.
		 */
		private boolean stillHeld(int idleWindow) {
			return stillHeld(null, idleWindow);
		}

		/**
		 * {@link #stillHeld(int)} for a trigger tracked through the vanilla use state ({@code exactUser}, see
		 * {@link TriggerRelease}; {@code null} for a repeat-only hold). Once the server has seen the use state
		 * ({@link #usesTrigger}), it is the hold: it ending is the release, to the tick. Until then - the client
		 * predicted a use-on-block instead (a hoe on dirt), or the item has not picked up its use-state components
		 * yet - the repeats still decide. So do they once the client turns out not to follow the use state
		 * ({@link #repeatClients}).
		 */
		private boolean stillHeld(@Nullable Player exactUser, int idleWindow) {
			if (exactUser != null && !repeatClients.contains(exactUser.getUniqueId())) {
				if (usesTrigger(exactUser)) {
					sawUse = true;
					return true;
				}
				if (sawUse) return false;
			}
			return ++idleTicks <= idleWindow;
		}

	}

}
