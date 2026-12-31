# Migrating off Gangland Warfare's weapon module

Weapons, ammunition, wearables and projectile combat left Gangland Warfare's `gangland-features/gangland-weapon`
module (last shipped in Gangland 0.8.4) and became **Bartizan**, a standalone Spigot plugin. Gangland 0.9.0 drops
the weapon feature entirely — there is no bridge module. This page is for a server owner moving an existing
install from "Gangland with the weapon module" to "Gangland + Bartizan".

## 1. What moved

Weapons, ammunition, wearables, their 22+2 YAML definition files, the recoil NMS
adapters (`gangland-compatibility/version-*`), and the `/glw weapon` / `/glw ammo` / `/glw item wearable` /
`/glw debug weapon` commands all leave Gangland and become Bartizan.

## 2. Install

1. Install **Keystone 1.9.0** (`Keystone-1.9.0.jar`) if not already present — Bartizan `depend`s on it.
2. Install **NBT-API** (`NBTAPI.jar`) if not already present — Bartizan `depend`s on it too (M3, gate-GG-review
   final review): Keystone's `NbtBridge.detect()` falls back to a no-op accessor when NBT-API is absent, which
   makes every Bartizan item inert, so this is a hard requirement, not optional. (Bartizan 0.2.0 to 0.6.2 only:
   from 0.7.0 on Keystone 2.0.0 stores item tags itself and NBT-API is not needed; see §20.)
3. Drop `Bartizan-0.2.0.jar` into `/plugins`, beside `Keystone-1.9.0.jar`, `NBTAPI.jar` and
   `Gangland_Warfare-0.9.0.jar`.
4. Restart the server (Bartizan, like every Keystone-based plugin here, wires its bean graph at `onEnable` — no
   hot-reload of the jar itself).

Bartizan soft-depends on `ViaVersion` and `PlaceholderAPI`; neither is required.

## 3. Data folder — copying customised YAML

On first boot Bartizan writes its own defaults to:

```
plugins/Bartizan/settings.yml
plugins/Bartizan/message/message_en.yml
plugins/Bartizan/weapon/<22 files>.yml
plugins/Bartizan/items/ammunition.yml
plugins/Bartizan/items/wearables.yml
```

A server that customised the old files under `plugins/Gangland_Warfare/` copies them to `plugins/Bartizan/` at the
**same relative paths** (`weapon/rifle.yml` stays `weapon/rifle.yml`, etc.) before first boot, then applies the one
required edit below. Do this before starting the server with Bartizan installed — Keystone's file recovery only
regenerates a *missing* file from the jar's bundled defaults, it does not merge an existing one.

### `items/wearables.yml` edit — `Jetpack:` → `Extra_Tags:` (superseded by §12 — historical, 0.1.0–0.3.0 installs only)

**Superseded as of 0.4.0**: the jetpack itself left `wearables.yml` entirely — see §12. This section stays for an
install still mid-upgrade from a pre-0.2.0 `Jetpack:` block on a Bartizan version before 0.4.0.

The wearable's jetpack-specific block was renamed and its keys lower-cased/flattened. Rename the block and its
child keys; values carry over unchanged. Before (Gangland 0.8.4):

```yaml
jetpack:
   ...
   Jetpack:
      Fuel_Key: "gasoline"
      Fuel_Consumption_Rate: 1
      Ascend_Power: 0.2
      Glide_Descent_Rate: -0.05
      Max_Speed_Y: 0.45
      Sound:
         Thrust:
            Default_Sound:
               Sound: ENTITY_BLAZE_SHOOT
               Volume: 0.6
               Pitch: 1.8
         Glide:
            Default_Sound:
               Sound: ITEM_ELYTRA_FLYING
               Volume: 0.4
               Pitch: 1.0
```

After (Bartizan 0.1.0):

```yaml
jetpack:
   ...
   Extra_Tags:
      fuel: "gasoline"
      fuel_current: 3600
      fuel_max: 3600
      jetpack_fuel_consumption_rate: 1
      jetpack_ascend_power: 0.2
      jetpack_max_speed_y: 0.45
      Sounds:
         Thrust:
            Default_Sound:
               Sound: ENTITY_BLAZE_SHOOT
               Volume: 0.6
               Pitch: 1.8
         Glide:
            Default_Sound:
               Sound: ITEM_ELYTRA_FLYING
               Volume: 0.4
               Pitch: 1.0
```

`fuel_current` / `fuel_max` are new explicit keys (the old code derived the current fuel from `Max_Fuel` at parse
time — Bartizan's default ships both at `3600`, matching the old default). Any other wearable that carries no
`Jetpack:`/`Extra_Tags:` block needs no edit at all.

Since 0.2.0 a wearable that still has the old `Jetpack:` block (and no `Extra_Tags:`) is translated at load time
with the 0.8.4 defaults and a `WARN` naming the wearable, so an un-migrated file keeps working; migrate it anyway
so the warning goes away and the values are visible where the code reads them.

Every other wearable field (`Material`, `Custom_Model_Data`, `Name`, `Base_Damage_Reduction`, `Leather_Color`,
`Lore`, `Traits:`) is unchanged.

## 4. Database — nothing to migrate

Gangland's `weapon` table only mirrored two values every weapon item already carries in its own NBT: the `uuid`
and `weapon` tags. Bartizan keeps no database at all — an item is recognised and its runtime instance rebuilt
from those tags on first use, so Gangland-era items keep working untouched. Leave `gangland.weapon` alone or
drop it; Bartizan never reads it.

Bartizan 0.1.0 briefly shipped its own copy of that table (`plugins/Bartizan/database/bartizan.db`) plus a
`.weapon-import-done` marker. 0.2.0 ignores both; delete them.

## 5. Permissions — the wearable node rename

Wearable permission nodes changed prefix because Bartizan is a standalone plugin, not a Gangland feature:

```
gangland.wearables.<key>   →   bartizan.wearables.<key>
```

(e.g. `gangland.wearables.police_vest` → `bartizan.wearables.police_vest`). Update any permission plugin
configuration (group files, LuckPerms templates, etc.) that references the old node — Bartizan does not read the
old prefix at all, so an ungranted new node behaves as "no permission", not as a fallback to the old grant.

Every other Bartizan permission is new and plugin-local (`bartizan.command.main`).

## 6. Settings that moved

Bartizan's `settings.yml` carries only the settings the weapon module actually read — `Language`, `Money_Symbol`
and `Block_Regeneration.*` (unchanged from the old section) — plus a `Debug.Enable` flag. There is no `Auto_Save`,
`Clean_Up` or `Database` section: Bartizan keeps no database (see §4). A leftover section from a 0.1.0
`settings.yml` is reported as an unknown key at boot and can be deleted.

## 7. Commands that moved

| Old (`/glw`, Gangland) | New (`/bartizan`, Bartizan) |
|---|---|
| `/glw weapon …` | `/bartizan weapon …` |
| `/glw ammo …` | `/bartizan ammo …` |
| `/glw item wearable …` | `/bartizan wearable …` |
| `/glw debug weapon …` | `/bartizan debug …` |

`/bartizan` has alias `/btz` (the old `/weapon` alias was removed in 0.5.1 — use `/bartizan weapon …` or
`/btz weapon …`).

## 8. Signs

`[WEAPON-BUY]`, `[WEAPON-SELL]`, `[AMMO-BUY]`, `[AMMO-SELL]`, `[WEARABLE-BUY]`, `[WEARABLE-SELL]` sign types no
longer exist as such — this half of the migration happens on the **Gangland side**: Gangland 0.9.0's
`LegacySignRewriter` recognises signs of these old types already placed in the world and rewrites them to the
generic `[ITEM-BUY]` / `[ITEM-SELL]` sign types with a `weapon:` / `ammo:` / `wearable:` item definition string, so
existing placed signs keep working without the owner re-placing them. This rewrite is not part of Bartizan itself
— see Gangland 0.9.0's own migration notes for its exact trigger conditions.

## 9. Known limitations (0.2.0)

- **Argument-framework errors are not localised.** Bad-argument / no-permission / not-implemented messages from
  Keystone's command argument tree use the framework's built-in English defaults — Bartizan's own
  `BartizanMessages` table does not (yet) supply overrides for them.
- **PlaceholderAPI is declared, not consumed.** `plugin.yml` soft-depends on it and `Placeholder` parameters exist
  in the relevant constructors, but no adapter wires a live `%bartizan_*%` placeholder resolver yet — every
  `Placeholder` argument is `null`.
- **`WeaponEntityDamageEvent.kind()` is effectively single-valued today.** Only `ThrowableAction` fires this
  event, and it always passes `DamageKind.EXPLOSION` — the other four enum values (`DIRECT`, `FIRE`, `BIOLOGICAL`,
  `MELEE`) exist for future firing actions, not because anything currently produces them.
- **Compiled against `spigot-api 1.16.5-R0.1-SNAPSHOT` — Keystone's API floor (`bukkit.version` in the root pom).**
  Newer Bukkit members are used only when the running server has them: `ItemMeta#setItemModel` (1.21.2+), the
  3-arg `Player#sendBlockDamage` and `Firework#setMaxLife` (1.19.4+) and `Material#getDefaultAttributeModifiers`
  (there on 1.18.2, not on 1.16.5) go through cached reflective lookups that are null on an older server; `Particle.BLOCK` resolves through
  `XParticle`; the protection enchantments are looked up by namespaced key (`Enchantment.getByKey`, present on
  both ends of the range); attribute modifiers use the five-argument `UUID` constructor, the one shape shared by
  1.16.5 and 1.21; `isClimbing()` became the `CLIMBABLE` block tag and `INFINITE_DURATION` became
  `Integer.MAX_VALUE`. Known ceilings below 1.19.4 are marked with `ponytail:` comments at the call sites
  (firework visuals self-detonate after the vanilla fuse, crack overlays are keyed per viewer). Anything added later that needs a newer API follows the same
  pattern: reflective or XSeries lookup, never a direct reference.
- **bStats plugin id ships as `0`.** Bartizan has not yet been registered on bstats.org; `0` is bStats' no-op id
  (metrics silently do nothing rather than throwing). The `number_of_weapons` chart is wired and will start
  reporting the moment a real id is set.

## 10. 0.3.0 (gates HA–HC) — the effects engine, beam weapons, biological status

- Shot, impact, empty-magazine, scope and reload-start/end sounds are no longer played by `bartizan-api` directly.
  The loader (`EffectsSectionParser.lowerLegacySounds`) lowers each configured `Shoot.Sound.*`/`Reload.Sound.*`
  slot into the matching `Effects:` hook, and `bartizan-plugin`'s `EffectRunner`/listeners play it from there — a
  weapon's own `Effects:` section, when present, replaces the lowered default entirely for that hook. `Reload`
  (`InstantReload`/`NumberedReload`) no longer plays the reload start/end sounds itself.
- `WeaponReloadCompleteEvent#isInterrupted()` is new: `true` when a reload was ended by a weapon swap rather than
  finishing normally, so a listener can tell a cancelled reload apart from a completed one.
- `WeaponRaytracer#fireInstant(RaytraceRequest)` now returns `boolean` — whether a living entity took the hit. The
  raytracer no longer fires `ON_MISS` itself; the firing action decides off this return value instead.
- **`ray_gun.yml` is re-categorised from `Category: biological` to `Category: beam` (gate `HC`)** — it becomes a
  `BeamWeapon` template instead of a `BiologicalWeapon` one, trading its potion payload for a piercing damage beam
  with the same charge-then-release feel. Existing ray gun items already in players' inventories keep working with
  no item edit needed: a weapon item's identity is its `weapon` NBT tag (the registry file name, `"ray_gun"` —
  see `WeaponItemSerializer#extract` and `Weapon.WeaponTag.WEAPON`), not its category. `WeaponService#getWeapon`
  resolves that tag against the *currently loaded* template (`WeaponAddon#getWeapon(type)`) and mints a fresh
  `copyWithUUID` of whatever type backs it today — now `BeamWeapon` — while ammo-left, durability and
  selective-fire all sync from the item's NBT tags generically, regardless of subclass. So the day this update
  ships, a player's existing ray gun item is simply reinterpreted as a beam weapon on next use; nothing needs to be
  reissued or converted.
- New `arc_lance.yml` (`Category: beam`) and a new `energy_cell` ammo type in `items/ammunition.yml`. `WeaponType`
  gains `BEAM` (`Category: beam` / `laser`).
- A biological weapon's hit is now a tracked **status** (`BiologicalData#getStatus()`, never `null`), owned by the
  new `status.StatusEffectService`: a boss bar and ambient particles the victim's allies can see, a shooter hit
  marker and action bar, a contagion roll that can spread the status to nearby players, and a consumed-item or
  worn-wearable (`sealed` trait) cure. Old files without `Shoot.Status:`/`Shoot.Feedback:` keep loading — they get
  a minimal status named after the weapon with a boss bar and hit marker only, no config edit required.
- `Shoot.Cumulative_Levels: true` (default `false`) makes a release at charge level N apply every
  `Effects_Per_Level` entry from `1..N` merged (strongest amplifier, longest duration per potion type) instead of
  only level N's own entry, so charging to the top level no longer silently drops the earlier levels' effects.
- `WeaponDeathListener` now credits a killer-less death (the common shape of a poison/wither finish) to the last
  shooter who applied the victim's active status, provided the last application landed within
  `Status.Kill_Credit_Window` ticks and that shooter is still online — same `WeaponKillEntityEvent` /
  `Death_Messages` / `On_Kill` path a direct kill already used.
- New api types: `weapon.dto.StatusData` (+ nested `Stacking`, `ContagionData`, `CureData`, `BossBarData`),
  `event.WeaponStatusApplyEvent` (cancellable), `event.WeaponStatusExpireEvent`. New `wearable.Wearable` trait:
  `sealed` — reduces the incoming level of a biological status rather than a damage/duration percentage.
- `Shoot.Charge_Feedback.Tracer_Color` now also defaults `Modifiers.Tracer` when the weapon declares no explicit
  tracer of its own, so a released biological shot draws a coloured line without any other config change.
- Ammo ids keep their Gangland spelling, commas included (`7,62`, `5,56`, or your own `1,25`): nothing to rename,
  and ammo items already in circulation keep resolving. `/bartizan ammo info` and `/bartizan weapon info` now print
  the id in quotes so Keystone's `JsonFormatter` no longer breaks the line at the comma.

## 11. Moving off WeaponMechanics (gate `HM`)

Not a Gangland-specific migration — for a server owner moving off the WeaponMechanics plugin entirely, or running
both side by side while switching over weapon by weapon.

`/bartizan import weaponmechanics [--dry-run] [--force] [path]` reads WM's `weapons/**/*.yml`,
`projectiles/*.yml` and `ammos/*.yml` (default `path`: `plugins/WeaponMechanics`) and writes a Bartizan
`plugins/Bartizan/weapon/<title>.yml` per weapon, translating what has a Bartizan equivalent and reporting
everything that doesn't (approximated or dropped, never silent) to
`plugins/Bartizan/import/weaponmechanics-<date>.txt`. `--dry-run` only writes that report; a weapon file is never
overwritten without `--force`. See `org.luckyraven.bartizan.importer.wm` in the package map below for the
translator classes, and `documentation/weapons-roadmap.md` §6 for the full mapping table.

Coverage, by design (see the roadmap's §6 "Deliberately not doing" list and the importer's own report lines for
specifics): gun/throwable/melee weapons import; WM's spring-back recoil model (`Speed`/`Damping`/`Smoothing`),
spread images, multi-layer airstrikes, per-block explosion regeneration tuning, `Firearm_Action`'s open/close
animation and `WeaponMechanicsCosmetics`-only sections (`Trail`, `Bullet_Zip`, `Third_Person_Pose`) have no
Bartizan equivalent and are reported, not translated. A WM weapon shaped like neither a gun, a throwable nor a
melee weapon (no `Shoot.Projectile_Speed`, no `Explosion`, no `Melee.Enable_Melee` — e.g. a consumable like WM's
own `Stim`) is skipped entirely.

Players' existing WM items keep working without being reissued: `WmItemConverterListener` (gated by
`settings.yml`'s `Import.Convert_WeaponMechanics_Items`, flipped on for the running session by a successful
import) rebuilds a held/clicked/carried item that still carries WM's own `weaponmechanics:weapon-title` NBT tag
into its imported Bartizan equivalent, carrying `ammo-left` over, the moment it's next held, clicked, or the
player logs in.

## 12. 0.4.0 — jetpack leaves Bartizan entirely (Gangland WS7)

The `jetpack:` entry left `items/wearables.yml` (deleted, not renamed) along with the `FUEL_EFFICIENT`-jetpack
comment and the legacy `Jetpack:`→`Extra_Tags:` migration converter (`legacyJetpackToExtraTags`, superseding §3.4
above). The jetpack is now a Gangland-owned item, defined in `gangland-gadget`'s own `items/jetpacks.yml`
(Gangland 0.9.2+) — Bartizan no longer knows about it as a catalogued wearable.

**Armour/trait loss, and the opt-in fix**: the jetpack's `Base_Damage_Reduction: 0.05` and
`Traits: {REINFORCED: 1, LIGHTWEIGHT: 2}` are gone by default — a rehomed jetpack is a plain fuel/thrust
chestplate with vanilla `IRON_CHESTPLATE` protection only. A server owner who wants those values back configures
an optional `Bartizan_Traits:` block in Gangland's `items/jetpacks.yml`; when Bartizan is installed, Gangland
registers that definition into Bartizan's wearable catalog through the new `WearableCatalog.register(String,
Wearable)` api method (added this version) so Bartizan's existing damage-reduction path applies to the jetpack
exactly as it did before — Bartizan gains no jetpack-specific code to do this, it is a generic external
registration hook any soft-dependent plugin can use.

**Data**: any shop/loot-chest entry that still references `wearable:jetpack` stops resolving — re-add it as
`jetpack:<id>` through Gangland's own item vocabulary. Bartizan keeps no database, so there is nothing to migrate
on this side.

**Fuel survives the move.** A jetpack chestplate given out before 0.4.0 still carries its old, Bartizan-stamped
`fuel_max` value (typically `3600`, the stock 0.3.0 default) — Gangland's re-stamp-on-equip migration
(`JetpackService.migrateLegacyJetpack`, Gangland 0.9.2 G4) only ever touches the item-identity tag, never
`fuel_max`/`fuel_current`, so a player's fuel and their maximum both carry over unchanged even if the item's
catalogue definition (now `items/jetpacks.yml`'s `Max_Fuel:`) has since been set to a different value. See
Gangland's own [`documentation/migration-0.9.2.md`](../../gangland-0.9.2/documentation/migration-0.9.2.md) for the
full re-stamp mechanics and every other Gangland-side change this version brings.

## 13. 0.5.0 (gates HO, HP) — staged reload, spyglass scope, crossbow aim pose

No file has to change. Two behaviours do change without a config edit, so read the first two bullets before
deploying.

- **Every instant reload now runs in three timed stages** (`open` 25 %, `insert` 60 %, `close` 15 % of
  `Reload.Cooldown`, rounded to whole timer periods). The magazine item is still consumed exactly once, at the
  `insert` commit, but the mid-reload sound now plays at a quarter of the cooldown instead of half, and short
  cooldowns (0–3 s and 6 s) have a zero-length `close`. Numbered (shell-by-shell) reloads keep their timing.
- **An interrupted reload resumes by default.** A swap, drop, death or lost magazine records the last committed
  stage; a reload pressed within `Reload.Stages.Resume_Window` ticks (default 60) skips the committed stages and
  restarts the interrupted one from its beginning. Set `Resume_Window: 0` on a weapon to keep the old
  restart-from-zero behaviour. Nothing is refunded or duplicated; an interrupt at `close` starts a fresh reload.
- New keys, all optional and documented in `rifle.yml`: `Reload.Stages.Resume_Window`,
  `Reload.Stages.Open/Insert/Close.Share` (normalised, instant reloads only). New hook `On_Reload_Stage`
  (`settings.yml` hook list), new HUD/PlaceholderAPI placeholders `%reload_stage%` (1-based) and
  `%reload_stage_max%`, new api event `WeaponReloadStageEvent`.
- **`Scope.Type: spyglass`** (1.17+): with `Information.Material: SPYGLASS` the scope becomes the vanilla spyglass
  use (zoom, raised arm for everyone watching, use slowdown), `Scope.Level` may be 0, and fire while scoped is
  the `F` key (the client swallows attack clicks during an item use). Set `Shoot.Trigger: left_click` on such
  weapons (`right_click` loads with a warning); `Zoom_Stacking` is ignored with a warning. On a server below 1.17
  the weapon loads as `Type: slowness` after one warning. Existing `Scope:` sections (`Type: slowness`, the
  default) behave exactly as before. Sample: the new bundled `weapon/scout.yml`.
- **A weapon whose `Information.Material` is `CROSSBOW` now carries one arrow in its item meta**, which makes
  the client draw the charged-crossbow hold pose while it is merely held. Existing crossbow weapon items gain the
  arrow on their next refresh; Bartizan denies the vanilla use on every right-click, so the arrow never fires.
  Prefer `Shoot.Trigger: left_click` on such weapons so the client does not predict a crossbow shot.
- Not yet play-tested on a real server: the spyglass skin rewrite keeping the vanilla use on 1.17 and 1.21, and
  the new instant-reload stage timing. Both are flagged in the roadmap's §9/§10 *As built* notes.

## 14. 0.5.0 → 0.5.1 — the docket fix wave

No `.yml` file has to change and no weapon/ammo/wearable definition needs an edit — every default-preserving fix
in this wave only closes a failure mode reachable by a hand-authored or future config, or by play that hit a bug.
Full detail, the per-system breakdown and every behaviour change is in
[`documentation/docket-fix-wave-0.5.1.md`](docket-fix-wave-0.5.1.md); this section is the condensed admin/consumer
checklist.

### Behaviour to re-check before/after upgrading

- **Off-hand weapon uses are inert** until gate HN's `Dual_Wield` lands — a right-click with the off hand no
  longer fires, throws, charges or sprays anything on any weapon type. A server that relied on off-hand guns,
  throwables or charge weapons (the off-hand path used to duplicate items and hand out unlimited grenades) loses
  that until HN.
- **A protection plugin now sees weapon-caused block breaks.** A vanilla `BlockBreakEvent` (as a
  `WeaponBlockBreakEvent`, see below) fires for every player-attributed weapon block break — raytrace hits and
  rocket/grenade explosion block damage alike — so WorldGuard/GriefPrevention/etc. can veto it exactly like a
  hand-mined block. A claim that previously "protected" against everything except weapons now also blocks weapon
  fire from breaking blocks inside it, if the region plugin's own rules say so.
- **`Armor_Piercing` values changed twice this wave** (first under-delivering, then over-correcting on toughness
  armor, now toughness-aware) — re-check any `Armor_Piercing` tuning against diamond/netherite-armored targets.
- **Spread bloom now actually accumulates.** `Shoot.Spread.Time`'s reset window is now honoured in ticks as
  documented (it was misread as milliseconds, so spread reset to `Starting_Spread` on nearly every shot), so any
  weapon with a non-zero `Spread.Change.Base` blooms further under sustained fire than it did in 0.5.0 — the
  shipped automatics (`minigun`, `mp5`, `rifle`, `golden_ak47`, `steyr_aug`, …) included. Re-tune `Time`/
  `Change.Base`/`Change.Bounds` if the old always-reset feel was relied on (`BZ-WM-02`). The shipped defaults
  were since re-tuned for real bloom (full auto fires up to 20 shots a second, which drove the old 1.5-2.5
  `Max` to 20-45 degree sprays): first shots are unchanged, `Change.Base` is small, `Max` sits at about 3-5x
  `Starting_Spread`, and `Reset_On_Bound` is `false`, so a long spray holds at `Max` instead of snapping back
  to pinpoint. New values (`Base`/`Max`): `rifle` 0.005/0.2, `steyr_aug` 0.005/0.18, `golden_ak47`
  0.012/0.24, `mp5` 0.006/0.22, `minigun` 0.004/0.3, `pistol` 0.02/0.14, `revolver` 0.03/0.18. An existing
  `plugins/Bartizan/weapon/` keeps its old files, so copy these values in by hand.
- **`CombatEligibility` is now enforced for the victim**, not just the shooter, on every weapon damage path (guns,
  beams, incendiary, melee, biological, explosions). A consumer already registering `CombatEligibility` for
  downed-player gating gets it enforced for free with no code change; nothing to do unless you relied on the
  previous gap.
- **`PlaceholderAPI` placeholders are now read-only** — `%bartizan_*%` never registers a weapon or mutates its
  ammo/durability/fire mode as a side effect of being read from PAPI's own thread.
- **A give command amount above the target material's max stack size now mints one uuid per physical item**,
  instead of one uuid shared across a whole stack — a shop/kit integration that gives large stacks through
  Bartizan's give path should expect N separate items back, not one N-sized stack.
- **`/weapon` no longer dispatches.** The `/bartizan` `weapon` alias was removed (it shadowed `WeaponCommand`'s
  own `weapon` subcommand); use `/bartizan weapon …` or `/btz weapon …`.
- **Wearable permission enforcement is now complete.** Hotbar-swap and plain right-click equip now go through
  `bartizan.wearables.<key>` the same as drag/shift-click always did — a server relying on the gap to let
  ungranted players wear a restricted wearable via those paths no longer can.
- **`Bartizan.onDisable`/`/reload` no longer resets Keystone's shared `PacketBridge`.** Disabling or reloading
  Bartizan no longer silently downgrades recoil/packet handling to a no-op for other Keystone-powered plugins
  still running on the same server.

### `bartizan-api` deltas

- **New: `weapon.modifiers.WeaponBlockBreakEvent extends org.bukkit.event.block.BlockBreakEvent`.** Fired by
  `BlockDamageManager.applyDamage(Block, BlockBreakModifier, Player)` (a new 3-arg overload; the existing 2-arg
  overload is unchanged and fires no event) for a weapon-caused block break with an attributable player. A
  consumer that needs to tell a synthetic weapon break apart from a real player punch checks
  `event instanceof WeaponBlockBreakEvent`, the same way Bartizan's own `WeaponInteract.onBlockBreak` does.
- **`event.WeaponChangeSelectiveFireEvent.getHandlerList()` is now `public`** (was `private`, unlike every other
  sibling event class) — Bukkit's reflection-based listener registration could never actually find this event
  before, so a consumer plugin can now genuinely listen for it for the first time.
- **`weapon.reload.ReloadType.createInstance(Weapon, Ammunition)` gained a required third `int amount` parameter**,
  and `ReloadType.getAmount()`/`setAmount()` were removed. The per-weapon reload amount used to live as mutable
  state on the shared `ReloadType` enum constant, so every weapon of the same `ReloadType` silently collided on
  whichever was parsed last; it now lives on `weapon.dto.ReloadData#getAmount()` (new field, default `1`). Only
  `Weapon`'s own constructor called `createInstance` in this codebase — a consumer that called it or the removed
  accessors directly needs to update the call site.
- **`wearable.Wearable.NBT_TRAIT_PREFIX` (`"wt_"`) and `NBT_BASE_REDUCE` (`"wr_base"`) constants were removed**,
  and `buildItem()` no longer stamps those tags — they were write-only, nothing in Bartizan or Gangland ever read
  them back (every consumer already resolves traits/base reduction live from the registry by
  `Wearable.NBT_KEY` alone). Any external tooling reading those raw NBT keys off a wearable item needs to stop.
- **`weapon.recoil.RecoilManager`'s public `clone()` override was removed.** It always threw
  (`RecoilManager` never implemented `Cloneable`) and a repo-wide grep found no caller; a future caller wanting a
  real shallow copy needs to add `Cloneable` back itself.
- **`Weapon#getModifiersData()` now always returns a non-null `ModifiersData`** for a weapon YAML with no
  `Modifiers:` section, instead of sometimes returning `null`. A caller that null-checked before reading it can
  drop the check.

See `documentation/docket-fix-wave-0.5.1.md` §3 for the full numbered behaviour-change list (config parser
warnings, importer changes, kill-credit fixes, stats/HUD fixes, and more) and §4 for what was deliberately left
deferred or out of scope.

## 15. 0.5.1 → 0.5.2 — trigger release

A gun kept firing after right-click was let go: 3 to 5 extra AUTO rounds on a gun that fires every tick, up to 8
ticks' worth on slower ones, and a `Cooldown` below 1 (`mp5` 0.1, `rifle` 0.5, `minigun` 0.05 — all truncate to 0) also cancelled and restarted
the burst every 8 ticks while held, resetting recoil. Spigot has no "right-click released" event: the client
re-sends right-click every 4 ticks while it is held and sends nothing on release. 0.5.2 fixes this in two layers.

- **Every server:** fire now ends at most 4 ticks after the last right-click repeat, whatever the cooldown, and a
  steady hold never cancels itself. SINGLE/BURST re-arming, the biological/beam charge release and the AUTO
  flamethrower's spray use the same per-tick counter (the first two with one tick of slack, so a repeat arriving a
  tick late can no longer fire a second SINGLE shot or release a charge mid-hold).
- **1.21.11+, on by default:** right-click-trigger gun items are made usable while held — an invisible vanilla use
  that never finishes, with no slowdown, sprinting kept, and no animation, sound or particles — so the server sees
  the release itself and fire stops on the very next tick. Switch it off in `settings.yml`:

  ```yaml
  Weapons:
     Trigger:
        Exact_Release_Detection: false
  ```

  The console says which mode is active at startup (`Trigger release: exact` or `Trigger release: repeat-based
  fallback (…)`). A server older than 1.21.11 always uses the fallback, and so does one whose item parser rejects
  the components (Bartizan tries them on a probe item at startup and logs a warning).

### Behaviour to re-check after upgrading

- **A gun item picks the use state up on its next rebuild** — its first shot, a reload, a refresh — so the first
  press with an old item still uses the fallback. Turning the switch off strips it again the same way.
- **Guns that stay on the fallback even on 1.21.11:** `Shoot.Trigger: left_click` guns (right-click is their scope),
  `Scope.Type: spyglass` guns (the spyglass use is the scope), and guns whose `Information.Material` has its own
  vanilla right-click use (bow, crossbow, trident, spyglass, buckets, boats, bundles, potions, throwables, food,
  blocks, …). Every shipped right-click gun (hoes, pickaxes, axes, shovels, horse armor) gets the exact mode.
- **On 1.21.11, left-click does nothing while the trigger is held** (vanilla: a client using an item swallows
  attack clicks), so a right-click-trigger gun toggles its left-click scope only while the trigger is up. Reload
  (drop key), selective fire (F / Shift+F) and the hotbar keys still work while firing.
- **Older and Bedrock clients:** with ViaBackwards, ViaRewind, Geyser-Spigot or floodgate installed on the server,
  the exact mode stays off and a startup warning names the plugin. A 1.21.2–1.21.10 client would be slowed to 20%
  and stop sprinting while holding right-click (it has `consumable` but not `use_effects`), and an older or Bedrock
  client may never send the release at all. If those plugins run on a proxy, the server can't see them: set the
  switch to `false`. Behind a BungeeCord/Velocity proxy the startup log says so, and a client caught sending
  right-click repeats through the use state (which a client following it never does) is switched to the fallback
  for the rest of its session; a 1.21.2–1.21.10 client that does follow the use state is still slowed. An anticheat that expects the vanilla item-use slowdown may flag players sprinting while firing.
- **A trigger held into a screen:** a client with a screen open sends no release until the screen closes. Death and
  a container the server opens end the burst at once. Chat, the player's own inventory and the pause menu (also
  alt-tab with pause-on-lost-focus) are client-side and invisible to the server, so a gun held firing into one of
  them keeps firing until it closes or the magazine runs dry — **known exploit:** up to one magazine of unattended
  fire (a player can hold right-click, press T and let go). Nothing resumes a burst after a reload, so it never
  goes further than that. The fallback stopped within 4 ticks there, since no repeats arrive while a screen is
  open; set the switch to `false` if one magazine is too much. (Pinned by
  `WeaponInteractTriggerReleaseTest#exact_longHoldWithoutRepeats_firesThroughoutAndStopsOnRelease` and
  `#reloadComplete_resumesNothing`.)
- **A burst a `Shoot.Circumstance` stops mid-hold** (e.g. `Sprinting: deny` once the player starts sprinting)
  stays stopped until right-click is released and pressed again, even after the circumstance clears — in both
  modes: the fallback's next repeat arrives as a press, is denied, and holds the trigger until the release.
- **A right-click held through a reload** does not resume AUTO fire on 1.21.11: release and press again once the
  reload is done (the fallback's repeats still resume it, as before). A resume would let a trigger held into a
  screen fire on reload after reload. A right-click pressed *during* a reload is denied its use, so on Paper the
  client's repeats carry the fire on once the reload ends, as in the fallback.
- **A press that stops its own use** — a `Cooldown` effect on the shot, or `HUD.Reload_Item_Cooldown` on an
  empty-magazine reload — or a use another plugin denies falls back to the repeats for that hold; on Spigot, which
  never resyncs the client, it ends after 4 ticks and needs a fresh press.
- A press rejected by `Information.Equip_Delay` or the fire-rate lock now needs a fresh press on 1.21.11 (the
  fallback resumed on the next repeat).
- **Fire rates are unchanged.** `Projectile.Cooldown` still truncates to whole ticks (`0.1`/`0.5`/`0.05` → 0 → a
  round every tick); that is a balance decision left for a later release.

### `bartizan-api` deltas

- **New: `Weapon#getItemFinisher()`/`#setItemFinisher(Consumer<ItemStack>)`** — a last pass over every item
  `buildItem` builds and `updateWeaponData` rewrites, shared by every copy of a template (like the placeholder
  resolver). Bartizan's own `WeaponAddon` sets it on every gun template; additive only.

## 16. 0.5.2 → 0.6.0 — NPC fire while moving (Keystone 1.13.0)

Install **Keystone 1.13.0** first; Bartizan 0.6.0 compiles against it. On an older Keystone the new NPC hooks below
are simply never called.

**Deploy 0.6.0 together with a consumer that sets each NPC's fire-rate scale, never ahead of it.** On its own,
Keystone 1.13's default scale of 1.0 makes every Bartizan NPC gun fire up to `aiTickRate` times faster (see below);
time-to-kill collapses until the consumer sets the scale.

- **NPC gun cadence counts server ticks.** Keystone 1.13 hands the weapon controller
  `aiTickRate / fireRateScale` server ticks per AI tick (`tick(int)`, the fraction carried), where 0.5.x took one
  tick off per AI tick. At the default scale 1.0, a cop on a 10-tick AI clock takes 10 ticks off per AI tick, so
  it fires about once per AI tick (the 5-tick floor now means 5 server ticks) instead of once every 5 AI ticks:
  guns at the floor fire 5x faster, a cooldown-20 SINGLE 10x (capped at one round per AI tick).
- **Parity value: `setFireRateScale(aiTickRate)` reproduces the 0.5.x cadence exactly, for every gun.** The
  controller then gets `aiTickRate / aiTickRate = 1` tick per AI tick, the same decrement 0.5.x made, so a
  cooldown of C still lasts C AI ticks (`C × aiTickRate` server ticks). This is the default a consumer tunes from:
  Gangland's per-tier fire-rate multipliers (cops, civilians) should start at the NPC's AI tick rate (10 for cops)
  and move from there. Until Gangland 0.12.0 ships those multipliers, nothing sets the scale. The factory's
  `fireRateMultiplier` still scales each cooldown as before.
- **Reload signal.** `isReloading()` mirrors the held weapon, so Keystone squads hear a member reloading and a
  reloading shooter backs off to the far edge of its band.
- **BURST rounds re-aim.** A burst remembers its target and the aim error Keystone applied when it faced it; each
  later round faces the target's current position with that same error, so a strafing target no longer walks out
  of the burst and the NPC shoots no straighter. A target that dies or leaves mid-burst ends the burst. SINGLE and
  AUTO are unchanged: each shot already follows Keystone's fresh facing.
- **Live shooter.** Citizens can replace an NPC's entity shortly after spawn; a controller bound to the spawn-time
  entity kept firing from the removed entity's last position. Create controllers with
  `NpcWeaponFactory.create(Supplier<? extends LivingEntity>, ...)` (e.g. `() -> npc.getEntity()`): the controller
  reads the shooter on every shot and skips firing, without throwing, while the supplier yields `null` or a
  dead/removed entity. The `LivingEntity` overload still works and binds that one entity, but that
  controller now goes silent once the entity is dead or removed (0.5.x kept firing from its last position), so a
  consumer still on it stops firing for the rest of the fight after a Citizens entity swap. Switch to the supplier.
- **Fixed with the Keystone bump:** a full-auto burst ending ran its end-of-burst cleanup (recoil reset, trigger
  tracking) twice on Keystone 1.11.2+.

### `bartizan-api` deltas

- `NpcWeaponController` now documents the inherited `isReloading()` and `tick(int)` (Keystone 1.13 SPI);
  no new methods of its own.
- `NpcWeaponFactory.create(Supplier<? extends LivingEntity> shooter, String, double, double)` - new overload
  (a `default` that throws `UnsupportedOperationException` for pre-0.6.0 implementations; Bartizan overrides it).

## 17. 0.6.0 → 0.6.1 — crit sound, per-player trigger release (Keystone 1.13.0)

Still on **Keystone 1.13.0**; no `bartizan-api` changes.

- **Critical hits are audible.** The shipped `settings.yml` `Default_Effects.On_Critical` was one soft
  `ITEM_SHIELD_BREAK` clunk for the shooter, buried under the hit sound. It is now two sounds: a sharp ding heard
  only by the shooter (`ENTITY_ARROW_HIT_PLAYER`, pitch 1.6, `Target: source`) and the vanilla crit crunch
  broadcast at the target (`ENTITY_PLAYER_ATTACK_CRIT`, `At: victim`). A weapon's own `Effects.On_Critical` list
  still replaces both. **An existing `settings.yml` keeps its old block** (a present `Default_Effects` section is
  used as written), so replace its `On_Critical` block by hand:

  ```yaml
  Default_Effects:
     On_Critical:
        - Type: Sound
          Sound: ENTITY_ARROW_HIT_PLAYER
          Volume: 1.0
          Pitch: 1.6
          Target: source
        - Type: Sound
          Sound: ENTITY_PLAYER_ATTACK_CRIT
          Volume: 1.0
          Pitch: 1.0
          At: victim
  ```

  Crits stay as rare as each weapon's `Damage.Critical_Hit.Chance` makes them; the `awp` (10) and `scout` (15) are
  the easiest to hear it on. A cop NPC that crits a player plays the crunch at the player; the ding goes to the
  NPC's own (fake) connection, so nobody hears it.
- **Exact trigger release per player.** 0.5.2-0.6.0 switched the exact mode off for the whole server as soon as
  ViaBackwards or ViaRewind was installed, so even 1.21.11+ clients got the repeat fallback (up to 4 ticks of fire
  after release). It is now decided per player: Bartizan asks ViaVersion (reflectively, still only a softdepend)
  for each client's protocol, and a client at 1.21.2 (protocol 768, the first with `minecraft:consumable`) or
  newer, including one newer than the server (e.g. 26.x through ViaVersion's forward translation), gets the exact
  stop on the first tick after release. An
  older client, or one whose version ViaVersion doesn't know, keeps the fallback; if ViaVersion can't be asked at
  all, one warning is logged and every player keeps the fallback until the next reload. The startup line reads
  `Trigger release: exact for 1.21.2+ clients, repeat-based fallback for older ones (asked per player through
  ViaVersion)`. **Geyser-Spigot or floodgate still switch the exact mode off for everyone** (a Bedrock client joins
  at the server's protocol, so ViaVersion can't single it out), with the old startup warning.
- **1.21.2-1.21.10 clients are slowed while holding right-click on a gun.** The gun items still carry the use-state
  components for everyone; ViaBackwards strips `use_effects` for these clients but keeps `consumable`, so they
  follow the never-finishing use and get the exact stop too, but without `use_effects` their client slows them to
  20% (and stops sprinting) while right-click is held. Clients below 1.21.2 lose both components and stay on the
  repeat fallback, unslowed. If the slowdown matters, set `Exact_Release_Detection: false` (the components come off
  every gun on its next rebuild).

## 18. 0.6.1 → 0.6.2 — gun hits no longer leave a player invulnerable (BZ-RT-24)

Still on **Keystone 1.13.0**; no `bartizan-api` changes, no config changes.

- **A player killed by gunfire no longer respawns immune to fall and mob damage.** A weapon hit clears the target's
  invulnerable flag so it lands, then puts back what `isInvulnerable()` read before. On Paper 1.21 that getter is
  not the raw flag: it is also true for a removed entity (a player on the death screen) and for a player whose
  client has not finished loading after a respawn or join. An NPC still firing at a dead or just-respawned player
  therefore switched the raw flag on, the respawn reuses the same entity, and the flag was saved to `player.dat`.
  The restore now writes `true` only when the flag reads false once cleared, i.e. only when it really was set.
  Players already carrying the flag are cleared on their next join by Gangland's join heal (`WaypointTeleport`).

## 19. 0.6.2 → 0.6.3 — ray targets from other plugins

Still on **Keystone 1.13.0**; additive `bartizan-api` changes, five behaviour changes, and one changed shipped weapon
file (`weapon/pistol.yml`, see the last bullet: an existing server must edit it by hand).

- **Another plugin can give a bullet something to hit.** A plugin whose targets are neither Bukkit entities nor
  blocks registers a `RayTargetProvider` on the ServicesManager. Bartizan asks every provider at each step of every
  ray; the nearest of entity, target and block wins (ties: entity, then target, then block). A target hit fires
  `WeaponRayTargetHitEvent` and ends the ray: no penetration, ricochet, `WeaponRaytraceImpactEvent` or
  `impactHandler` for it. See `documentation/bartizan-api.md`, "0.6.3 API delta".
- **A target hit loses damage with distance, like a living target.** The event's `getDamage()` is the bullet's
  damage plus a gun's `Damage.Dropoff` for the straight distance from the shot's origin to the impact point, then
  the flat damage, never below zero. A target and a living entity at the same spot get the same drop. Armour,
  wearables, critical hits and hit zones do not apply. A weapon that is not a gun has no drop; the
  rocket launcher is a gun, so its `Damage.Dropoff` applies.
- **Behaviour change: a vehicle or other non-living entity hit by a gun now takes less at range, like a living
  target.** Its damage (the `WeaponRaytraceImpactEvent` a car listener reads) is now the same as a ray target's at
  that spot: the bullet's damage plus the gun's `Damage.Dropoff`, then the flat damage, never below zero. In 0.6.2 it
  had no drop, so a car took full damage at any range. A gun without a drop and a weapon that is not a gun are
  unchanged. A living target's damage is unchanged.
- **Behaviour change: a blast now reaches non-living entities.** A rocket's or grenade's explosion fires one
  `WeaponEntityDamageEvent` with `DamageKind.EXPLOSION` for each minecart, boat or other object in it, with the
  shape, falloff and `Exposure` (line of sight, aimed at the middle of the object) a living victim at that spot
  gets. In 0.6.2 a rocket's blast never reached a car, and a grenade fired full damage, with no falloff or cover, at
  every non-living entity in range, dropped items included. Left out now: dropped items, experience orbs,
  projectiles, item frames, paintings, falling blocks, area effect clouds, display, marker and interaction entities, and
  Bartizan's own visuals. Bartizan only fires the event (the object has no health); the shooter must be a player,
  as for a living victim. A blast reaches entities only, not registered ray targets.
- **Behaviour change: a hit on an object counts nothing in player stats.** A blast on a car or any other non-living entity fires the
  event above, and a bullet on one fires `WeaponRaytraceImpactEvent`, but the stats count a hit and damage dealt only
  for a player or another living victim. Armor stands count as objects. A player who dies inside a car from a bullet
  is counted like any other kill: a kill for the shooter and a death for the victim. In 0.6.2 a grenade counted a hit
  and its full damage for every non-living entity in range. Numbers already saved in the stats files are not corrected.
- **A player's own blast damages their own car.** `Owner_Immunity` and `Ignore_Teams` cover living victims only, so
  they do not cover an object: the event fires for the shooter's own car too.
- **Behaviour change: an Interaction entity (Minecraft 1.19.4 or later) is air to every weapon.** It no longer stops
  a shot, a beam or a melee swing, and it gets no blast event. A right click on one that another plugin has already
  cancelled no longer fires the gun. A right click on one that no plugin used works like a right click in the air: it
  fires, throws, sprays, charges or scopes, because the client sends no second packet there. A left click on one that no plugin used fires a `left_click` gun, swings a melee
  weapon and toggles the scope of any other scoped weapon, once per click, also when the client sends no arm swing
  (`Interaction#setResponsive`). For a plugin that uses these clicks itself: cancel the right click before Bartizan's
  `NORMAL` handler. Bartizan cancels the left click at `LOWEST` while a weapon is held, so only an earlier `LOWEST`
  listener can claim it. Known limit: on a box that sends no swing, one left click in the air within 150 ms after a
  click on the box does not toggle the scope. Checked on
  a server (1.21.11): the right click with a `right_click` pistol, on a box another plugin used and on one nobody
  used. The other weapons and the left click have unit tests only.
- **Without a provider, ray targets change nothing.** A gravity shot ends its drop arc on a target it hits; every
  other shot, a gravity shot on a non-living entity included, keeps its 0.6.2 path.
- **A rocket no longer stops on its own visual.** A projectile weapon (`rocket_launcher`; `flare_gun` uses the same scan) draws
  a fireball or firework that flies ahead of the rocket's first step. The rocket's entity scan found that visual about
  two blocks from the muzzle and exploded there, so nothing farther than about six blocks was reached; a visual that
  stayed on the ray hid the entities behind it. Bartizan's own projectile visuals are now left out of the scan;
  the rocket was checked on a server, the flare was not.
- **Behaviour change: the shipped pistol now loses damage with distance.** `weapon/pistol.yml` gained
  `Damage.Dropoff` (`"15 -1"`, `"25 -2"`), so a pistol shot does its `Base` 5 under 15 blocks, 4 from 15 blocks and 3
  from 25 blocks (its `Distance` is 30). The two numbers are a first proposal for the tuning session. Bartizan never overwrites a weapon file that is already in `plugins/Bartizan/weapon/` (a
  default is copied only when the file is absent, and none of the shipped weapon files carries a `Config_Version`),
  so an existing server keeps its old pistol, with no drop, until you add these three lines under the pistol's
  `Shoot.Projectile.Damage` by hand (`Dropoff:` at the same indent as `Base`), or delete `pistol.yml` and let it be
  recreated:

  ```yaml
  Dropoff:
     - "15 -1"
     - "25 -2"
  ```

  No other shipped weapon has a `Dropoff` (`awp.yml` carries a commented example only).

## 20. 0.6.3 → 0.7.0 — native item tags (Keystone 2.0.0, phase H23)

Keystone 2.0.0 stores custom item tags in the item's `PersistentDataContainer` instead of through NBT-API. Bartizan
0.7.0 is built for it.

- **Install:** replace Keystone and Bartizan in the same restart (and Gangland Warfare 0.25.0 with its module jars,
  if installed). Bartizan no longer `depend`s on NBT-API; remove `NBTAPI.jar` unless another plugin needs it. The
  full upgrade guide, backups first, is in Keystone's `docs/phase-h23-item-tags.md`.
- **One-way.** Once 2.0.0 writes or converts an item, Bartizan 0.6.x no longer recognises it. The only rollback is
  restoring the backups.
- **Version gate:** Bartizan 0.7.0 on a Keystone older than 2.0.0 refuses to enable with one line:
  `Bartizan 0.7.0 needs Keystone 2.0.0 or newer, found <version>. It stays disabled.` Bartizan 0.6.x on Keystone 2.0.0
  is reported by Keystone (`... was built for Keystone 1.x and will damage or lose item tags. Update it now.`).
- **Old items keep working.** Keystone reads the tags NBT-API wrote. Weapons, wearables and ammunition made before the
  upgrade are recognised as before; weapons and wearables move each tag as it is next written.
- **Ammunition is matched by identity.** A stack is ammunition of type A when its material is A's and its `ammo` tag
  is the text A's name. Finding, counting and consuming ammo (`WeaponService.hasAmmunition`, the reload's type pick,
  the instant and numbered reload consume, the numbered reload's shell count) no longer compares with a freshly built
  stack (`containsAtLeast`/`removeItem`/`equals`), so an old stack, a new stack and one whose display name or lore
  changed since are all used. Consequences:
  - the amount taken per reload is unchanged, taken in slot order across stacks from the storage slots (hotbar and
    main inventory) only;
  - the numbered reload's shell count now counts the same storage slots it consumes from; before, ammo in the off
    hand or an armour slot raised the count but could never be taken;
  - a renamed (anvil) or re-lored ammo stack, or one whose PlaceholderAPI-resolved name differs from the player's
    current one, now loads the weapon too.
- **Conversion:** when a reload starts, the stacks of the ammo it picked are converted (`Ammunition.migrate`) so old
  and new stacks merge into one again; changed slots are written back. Rounds handed back by
  `Unload_Ammo_On_Reload` are converted the same way first. A stack is converted only after its `ammo` value named a
  registered ammunition on the right material: an `ammo` tag of another plugin (an int, an unknown name, a known
  name on another material) is never counted, consumed or converted. The item refresher still rebuilds a stack whose
  `ammo` tag names a registered ammunition on another material (a shop entry saved before a `Material` change) to
  the current config, as in 0.6.2. Bartizan's item vocabulary no longer claims a stack whose `ammo` tag names no
  registered ammunition (before, any stack with an `ammo` tag was described as Bartizan ammunition).
- **Known limit:** matching is by identity, not by name or lore, so ammo survives config changes to either. A foreign
  item on the same material whose generic `ammo` tag equals a Bartizan ammunition name (for example another plugin's
  prize item tagged `ammo=shell` on `IRON_NUGGET`) is therefore counted and consumed by a reload, and a reload's
  conversion moves its `ammo` tag from the root into Keystone's `keystone:` namespace, where the other plugin no
  longer reads it. Avoid giving another plugin's items an `ammo` tag naming a Bartizan ammunition.
- **Until converted, old and new ammo do not merge** in an inventory (a fresh `/btz ammo give` lands in its own
  slot). Nothing is lost; the next reload merges them.
- **`Extra_Tags`:** a name Keystone cannot store (over 246 characters once encoded) is reported at load as
  `wearable.extra_tag_name` and skipped; the wearable's other tags still work.
- **Not converted:** old throwable stacks (grenades) are not converted by a reload; until each of their tags has
  been rewritten they do not merge with newly given ones. They still work.
- **New API (`bartizan-api`):** `Ammunition.matches(ItemStack)`, `count(Inventory)`, `take(Inventory, int)` and
  `migrate(Inventory)`; `Reload.migrateAmmo(PlayerInventory)` (protected).

## 21. 0.7.0 → 0.7.1 — shots at players on Spigot

Replace the jar. No configuration or API change; Keystone 2.0.0 or newer, as before. On Spigot, take Keystone 2.0.2 as
well: before it, every shot there logs an error and the view does not kick.

**Fixed, on every Spigot version and on Paper 1.16.5.** An empty armour slot of a player is `null` there; Paper gives an air
stack from 1.18.2 at the latest. Bartizan did not expect `null`:

- A shot at a player with any empty armour slot did nothing: no damage, no ammo used, one error in the log. Mobs were
  not affected.
- Worn effects (`Effects_While_Worn`, `On_Equip`, `On_Unequip`) never ran for such a player, with a warning every second
  (`wearable effects tick failed`).

Checked with two players and the same shots on Paper 1.16.5 and Spigot 1.21.11. 0.7.0: health stays at 20 and the ammo
count does not move, with or without a chest piece. 0.7.1: 5 damage per body shot without armour; with `hazmat_chest`
4.64, its slowness, and wear on the piece. The `null` slot itself was read on Spigot 1.20.4, 1.20.6, 1.21.1, 1.21.3 to
1.21.6, 1.21.8, 1.21.10, 1.21.11 and 26.1.2.

**Still open:**

- A weapon or wearable with an `Attributes:` section cannot be created on some servers. Fixed in 0.7.2, see §22.
- On 1.16.5 and 1.18.2, saved weapon statistics cannot be read back (`Can not set final java.util.EnumMap field ...
  zoneHits`). Fixed in 0.7.3, see §23.

## 22. 0.7.1 → 0.7.2 — items with an `Attributes:` section

Replace the jar. No configuration or API change; Keystone 2.0.0 or newer, as before.

**Fixed:**

- `awp`, `scout` and any other weapon with `Attributes:` could not be created on Spigot 1.20.4 to 1.21.11 and on Paper
  1.16.5, 1.18.2 and 1.20.4: the give command failed (`this.attributeModifiers is null`) and loot tables skipped the item.
- `hazmat_chest` and any other wearable with `Attributes:` or the `SWIFT` trait could not be created on Spigot 1.20.4 to
  1.21.11 and on Paper 1.16.5 and 1.18.2 (the same error, or `Modifier is already applied!`).
- Such a wearable lost the armour points of its own material on Paper 1.21.11, although `wearables.yml` promises that
  `Attributes:` come on top of them. `hazmat_chest` had 4 armour there and has 7 now: 3 from the leather, 4 configured. On
  1.16.5, where the server cannot be asked for a material's own points, they come from a table in Bartizan.

Pieces made with an older version keep the values they were made with; a newly given or refreshed one has the right ones.

Checked on Paper 1.16.5, 1.18.2, 1.20.4 and 1.21.11 and on Spigot 1.20.4, 1.20.6, 1.21.1, 1.21.3 to 1.21.6, 1.21.8,
1.21.10 and 1.21.11: all 25 shipped weapons and 16 wearables are created, and every vanilla armour piece keeps its own
points beside a configured one. With two players on Paper 1.16.5, 1.18.2 and 1.21.11 and Spigot 1.21.11: carrying the AWP
slows by 5 %, its shot does 55 damage, and 51.4 against `hazmat_chest`, which still gives 7 armour after leaving and joining
again. `scout` was created on every one of these servers but not fired.

**Still open:** Bartizan does not start on Spigot 26.1.2, 26.2 and 26.3 (0.7.1 and 0.7.2 alike): XSeries 13.6.0, which Keystone
ships, cannot read a version number like `26.2` (`Failed to parse server version`).

## 23. 0.7.2 → 0.7.3 — weapon statistics on 1.16.5 and 1.18.2

Replace the jar. No configuration or API change; Keystone 2.0.0 or newer, as before.

**Fixed:** on 1.16.5 and 1.18.2 a player's saved weapon statistics (`plugins/Bartizan/stats/<uuid>.json`) could be written
but not read back. From the second session on, every shot, hit and kill of that player logged `Can not set final
java.util.EnumMap field ... zoneHits`, nothing was counted, and the statistics command failed. The Gson those servers ship
(2.8.0 and 2.8.9) cannot fill that field; 1.20.4 and newer were never affected.

The files themselves were never damaged. They are read again as they are, so the old numbers come back.

Bartizan now compiles and tests against Gson 2.8.0, the version 1.16.5 ships, instead of 2.10.1. With 2.10.1 the test that
saves and reloads the statistics passed and hid this fault.

Checked with two players on Paper 1.16.5 and 1.18.2, each with a file an older Bartizan had saved there (5 pistol shots,
1 hit). 0.7.2: the error above, and the file stays at 5 and 1 after two more shots. 0.7.3: the command shows 5 and 1, two
more hits make it 7 and 3, no error. The save and reload test passes with Gson 2.8.0, 2.8.9 and 2.10.1.

## 24. 0.7.3 → 0.7.4 — the rifle and the Steyr AUG reach 60 blocks

Replace the jar. No API change; Keystone 2.0.0 or newer, as before.

**Fixed:** bullets of the `rifle` and the `steyr_aug` ended after 10 blocks, sooner than those of the pistol (30). Both now
fly 60 blocks.

**A server that already has these files keeps its own values.** To get the new range, set `Shoot.Projectile.Distance: 60` in
`plugins/Bartizan/weapon/rifle.yml` and `plugins/Bartizan/weapon/steyr_aug.yml`, then reload.

**With Gangland:** officers and civilians who carry one of these guns already shoot at a target they can see from further away
than 10 blocks. Those bullets now arrive, so they are more dangerous at a distance.

## 25. 0.7.4 → 0.7.5 — every weapon does its job

Replace the jar. Keystone 2.0.0 or newer, as before. All 25 shipped weapons were tested in the game on 30 December 2026;
this version repairs what was wrong.

**A server that already has the weapon files keeps its own values.** The repairs in the code work at once. The new numbers
do not: copy these keys into `plugins/Bartizan/weapon/`, or delete the file and let the plugin write it again, then reload.

| File | Keys |
|---|---|
| `rocket_launcher.yml` | `Shoot.Projectile.Damage`: `Base: 100`, `Explosion_Radius: 6.0`. `Shoot.Projectile.Explosion`: `Exposure: line_of_sight`, `Knockback: 2.5`, `Block_Damage: true`, `Block_Radius: 3.0`, `Block_Restore_Ticks: 600`. The blast sound under `Effects.On_Explode` |
| `grenade.yml` | `Throw.Explosion_Damage: 40`, `Throw.Explosion.Shape: sphere`, `Throw.Explosion.Exposure: line_of_sight`, and the sound under `Effects.On_Explode` |
| `molotov.yml` | `Throw.Fuse_Time: 200`, `Throw.Explosion.Detonation.Impact_When` with `block` and `entity`, and the sounds under `Effects.On_Explode` |
| `flamethrower.yml` | `Modifiers.Flat_Damage: 0.4` |
| `ray_gun.yml` | `Shoot.Beam.Damage`: `Base: 5.0`, `Per_Level: 5.0` |
| `flare_gun.yml` | `Shoot.Projectile.Damage.Fire_Ticks: 100`, shot sound `Volume: 6.0` |
| `rifle.yml`, `mp5.yml` | `Shoot.Projectile`: `Per_Shot: 3` (burst mode only), `Cooldown: 1` |

**New keys**, both optional, under any `Explosion:` section: `Block_Radius` (how far blocks break, `0` = as far as the blast
hurts) and `Block_Restore_Ticks` (when they are back, `0` = `Block_Regeneration.Restore_Delay_Ticks`).

**What behaves differently**

- **Every weapon asks before it does anything.** Flash, smoke, fire, sickness, push and blades do nothing where another plugin
  refuses the damage. Fire blocks fire a `BlockIgniteEvent` first.
- **God mode** (the entity's invulnerable flag) protects a player from every weapon.
- **Blocks broken by a blast come back**, all blocks of one crater together, and only when nobody is in it. Whoever stays for
  another 30 seconds is lifted out. Chests, signs and everything else with contents, doors, beds, tall plants and blocks as hard
  as obsidian never break. Torches, pictures and item frames stay where they are. A normal stop of the server closes every
  crater; after a crash the craters of the last 30 seconds can stay. Set `Block_Damage: false` if you do not want craters.
- **A throwable with `Explosion_Radius: 0` and some `Explosion_Damage` is a blade**: it hits the first one it touches. The
  tomahawk works like that, also with its old file.
- **The syringe gun does its `Base_Damage`**, and the effects of the level last as long as the status. The durations in
  `Effects_Per_Level` only count for instant effects now. Leaving the server stops the clock instead of healing; a restart of the server heals. A death by the sickness always counts
  for the shooter: `Status.Kill_Credit_Window` is not used any more.
- **Penetration:** one bullet hurts each person once. It used to hurt somebody at the edge twice.
- **A kill counts even when another plugin removed the death message**, so weapons get their cop and civilian kills.

## 26. 0.7.5 → 0.7.6 — new gun files

The gun numbers moved into one block, `Stats`. Every gun has a `Class` line. All keys are in
[gun-files.md](gun-files.md).

### What you have to do

| Your files | What to do |
|---|---|
| Shipped files of the old layout (0.7.5 and older), changed or not | They are renamed to `name-old.yml` and the new file is in place. Put your changes into the new file by hand |
| Shipped files already in the new layout that you never changed | Nothing. They are replaced |
| Shipped files already in the new layout that you changed | Yours stays. The new file lies beside it as `name.yml.new` |
| Your own guns | Write them again. A few lines are a whole gun. Without a `Class` line a gun is not loaded |
| Shipped knives, throwables and other weapons with `Recoil.Amount` or `Recoil.Pattern` | Same as the shipped files of the old layout above: renamed to `-old.yml`, new file in place |
| Your own other weapons with `Recoil.Amount` or `Pattern` | Write `Recoil.Up` and `Recoil.Side` |

The numbers changed their meaning too, so do not copy them one to one.

### Old key → new key

| Old | New |
|---|---|
| `Information.Category: gun` | `Class` (top of the file) |
| `Shoot.Projectile.Damage.Base` | `Stats.Damage` |
| `Shoot.Projectile.Damage.Head` (extra damage) | `Stats.Head` (factor) |
| `…Damage.Legs`, `…Damage.Feet` | `Stats.Legs` (factor, one for both) |
| `…Damage.Body`, `…Damage.Arms`, `…Damage.Back` | Removed |
| `…Damage.Dropoff` (list of steps) | `Stats.Damage_Far` and `Stats.Full_Damage_To` (straight line) |
| `…Damage.Fire_Ticks`, `Critical_Hit`, `Armor_Damage`, `Owner_Immunity`, `Ignore_Teams`, `Knockback` | The same names, directly under `Shoot.Projectile` |
| `…Damage.Explosion_Damage`, `Explosion_Radius` | `Shoot.Projectile.Explosion.Damage`, `.Radius` |
| `Shoot.Projectile.Distance` | `Stats.Range` |
| `Shoot.Projectile.Cooldown` (ticks) | `Stats.Fire_Rate` (rounds a minute) |
| `Shoot.Projectile.Per_Shot` | `Stats.Burst` |
| `Shoot.Projectile.Pellets` | `Stats.Pellets` |
| `Shoot.Spread.…` | `Stats.Spread.…` (degrees) |
| `Shoot.Recoil.Amount`, `Pattern` | `Stats.Recoil.Up`, `Side` (degrees) |
| `Shoot.Recoil.Push`, `Power_Up` | `Stats.Recoil.Push`, `Power_Up` |
| `Modifiers.Armor_Piercing` | `Stats.Armor_Piercing` |
| `Ammunition.Capacity` | `Stats.Magazine` |
| `Ammunition.Restore` | `Stats.Reload_One_By_One` (one round, or the whole magazine) |
| `Reload.Cooldown` | `Stats.Reload_Time` (seconds) |
| `Scope.Level` | `Stats.Zoom` |
| Equip delay and movement speed of a gun | `Stats.Aim_Time`, `Stats.Move_Speed` |
| Nothing | `Npc.Rounds`, `Npc.Pause` |

### Also different in play

- Fire rate is kept exactly. Changing the hotbar slot gives no extra shot.
- Spread depends on aiming, sneaking, walking and jumping.
- The recoil no longer turns the view to the right.
- A gun without `Weapon_Consumed` is no longer gone after its first shot.
- The WeaponMechanics importer writes the new layout.

## 27. 0.7.6 → 0.7.7 — new sounds

All sounds of a gun are in one block, `Sound:`, at the root of the gun file. The shot, the reload, the empty click,
the aim and the explosion sounds are all there. The list of moments and every key is in
[gun-files.md](gun-files.md), chapter "Sounds".

### What you notice

- Players without the resource pack now hear the Minecraft sounds of the guns. Before, nine guns could be silent for
  them.
- A far shot arrives a little later than the gun is fired: about one tick for every 10 blocks.
- Guns are heard from different distances (`Heard_Blocks`): pistols 96 blocks, rifles 160, snipers 256.
- The shipped guns have new Minecraft sounds. The old ones were never heard well; reloading the M4 played the death
  sound of the Wither.
- Fewer sounds are sent at once in a big fight.

### What you have to do

| Your files | What to do |
|---|---|
| Shipped gun files | Nothing. Their sounds are in the `Sound:` block now |
| Your gun files with `Shoot.Sound`, `Reload.Sound` or `Scope.Sound` | Nothing. The old blocks still work, and your guns keep their sounds. Move a sound into `Sound:` when you want to change it |
| Your gun file with a sound entry in `Effects:` for the same event (for example On_Shoot) | The sound in `Effects:` plays, and every sound of the `Sound:` block for that event is silent (for `On_Shoot`: all shot sounds, near and far). Move your sound into `Sound:` to have both |
| Your own `Default_Sound` and `Custom_Sound` | Still read. `Default_Sound` becomes the layer `Main`, `Custom_Sound` becomes the layer `Pack`. A `Default_Sound` beside a `Custom_Sound` was never heard and stays out: players without the pack hear the new Minecraft sounds |
| Your own weapon without a `Class` (knife, grenade, beam, flamethrower, syringe gun) | It gets only the base sounds, so write its own `Shot`, `Explode` and so on in `Sound:` |
| `settings.yml` (old file) | Nothing. Its old sounds for `On_Critical` and `On_Explode` in `Default_Effects` are left out if you never changed them. If you changed one, yours plays in place of the new one |
| `settings.yml` (you want the pack rule for another plugin's pack) | Add a block `Sounds:` with the line `Pack_Check: any_pack` below it. The default is `auto` |
| `plugins/Bartizan/sounds.yml` | New file, shipped with the plugin. Its `Base` block holds the sounds every gun shares. Edit it only if you want the same change for all guns |

### Old blocks still work

Your old guns do not have to be changed. The order is: `sounds.yml` `Base`, then the class block, then the gun
file's `Sound:` block. The old blocks of the gun file are read into the same place. Only a sound in `Effects:` for the
same event silences the sounds of that event.

### How a player hears a shot

- With Gangland and the resource pack loaded: the pack sounds.
- With Gangland and the pack refused, failed or still loading: the Minecraft sounds.
- Bartizan alone, without a pack: the Minecraft sounds.
- Another plugin's pack and no Gangland: the Minecraft sounds. If you put the gun sounds into that pack, set
  `Pack_Check: any_pack`.

## 28. 0.7.7 → 0.8.0 — gun attachments

Nothing to do. The server keeps working as it did, and no gun has an attachment until an admin gives one.

### What you notice

- Guns can take attachments. Five come with the plugin. The chapter "Attachments" in
  [gun-files.md](gun-files.md) explains them.
- A new command `/attachments` shows the page of the gun in your hand. Its permission is `bartizan.attachments`, and
  everyone has it.
- Attachments do not appear on their own. An admin gives them with `/bartizan attachment give`. Crafting comes in a later
  version.

### What is new on the server

| New | What to do |
|---|---|
| The folder `plugins/Bartizan/attachment/` with five files | Nothing. The files come at the start |
| New texts in `message/message_en.yml` (the block `Attachments:` and `Attachment:` under `Commands:`) | Nothing. If you have your own text file, the new texts come from the plugin until you add them |
| Your gun files | Nothing |
