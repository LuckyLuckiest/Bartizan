# Bartizan

Standalone Spigot weapons plugin: weapons, ammunition, wearables, projectiles and reflective recoil. Split out of
Gangland Warfare's `gangland-features/gangland-weapon` module in the Bartizan wave (2026-09-08) so weapons can be
installed on any Keystone-powered server, not just Gangland's.

## Install

Drop `Bartizan-0.7.2.jar` beside `Keystone-2.0.0.jar` in `/plugins`. Bartizan `depend`s on Keystone only: since
0.7.0 Keystone stores item tags itself, in the item's `PersistentDataContainer`, and still reads the tags NBT-API
wrote on items made before the upgrade, so NBT-API is no longer needed. Bartizan refuses to enable on a Keystone
older than 2.0.0 and logs `Bartizan <version> needs Keystone 2.0.0 or newer, found <version>. It stays disabled.`
Upgrading an existing server is one-way: back up first, then replace Keystone, Bartizan and Gangland Warfare (with its
module jars) in the same restart, following `documentation/migration.md` §20.
Soft-depends on `ViaVersion`, `PlaceholderAPI`.

## Data folder

```
plugins/Bartizan/settings.yml
plugins/Bartizan/message/message_en.yml
plugins/Bartizan/weapon/<25 files>.yml
plugins/Bartizan/items/ammunition.yml
plugins/Bartizan/items/wearables.yml
```

Bartizan keeps no database. A weapon item's identity and state live in its own NBT (`uuid`, `weapon`, `ammo-left`,
`selective-fire` tags) and the runtime registry is rebuilt from those tags on first use. A `database/` folder or a
`.weapon-import-done` marker left behind by 0.1.0 is ignored and can be deleted.

## Modules

| Artifact | Purpose |
|---|---|
| `bartizan-api` | The weapon/ammo/wearable model and service contracts (`BartizanApi`, `WeaponCatalog`, events, `NpcRangedAttack` SPI impl surface). `provided` scope in every consumer; zero `net.minecraft`, zero `org.bukkit.craftbukkit`, zero `org.luckyraven.gangland` symbols. |
| `bartizan-plugin` | The runtime: services, listeners, commands, item vocabulary. Shaded into `Bartizan-0.5.0.jar`. Never a dependency of anything else. |

Consumers (e.g. Gangland Warfare's `gangland-features/*` modules) depend on `bartizan-api` at `provided` scope and
discover `BartizanApi` through Bukkit's `ServicesManager` at runtime — Bartizan never names a consumer's types, and
a consumer never names Bartizan's plugin-side (`bartizan-plugin`) types.

See [`documentation/bartizan-api.md`](documentation/bartizan-api.md) for the service table and a worked resolution
example, and [`documentation/migration.md`](documentation/migration.md) for what server owners moving off an older
Gangland Warfare weapon module need to do.

0.5.1 is the "docket fix wave": 108 rows from the LuckyRaven cross-project bug docket, 107 fixed and 1 partial. See
[`documentation/docket-fix-wave-0.5.1.md`](documentation/docket-fix-wave-0.5.1.md) for the per-system breakdown and
every behaviour change an admin or consumer plugin should know about, and `documentation/migration.md` §14 for the
condensed upgrade checklist.

0.5.2 fixes guns firing on after right-click is released: fire stops at most 4 ticks after the last right-click
repeat on any server, and on the first tick after the release on 1.21.11+, where gun items are made usable while
held (`settings.yml` `Weapons.Trigger.Exact_Release_Detection`, on by default). See `documentation/migration.md`
§15.

0.6.0 needs Keystone 1.13.0. NPC gun cadence now counts real server ticks and scales with the NPC's fire-rate scale
(the consumer's per-tier multiplier), a reloading NPC tells its squad, and a BURST's later rounds keep tracking a
moving target with the same aim error. Deploy it with a consumer that sets that scale (the NPC's AI tick rate keeps
the 0.5.x cadence exactly): at the default 1.0 NPC guns fire up to 10x faster. See `documentation/migration.md` §16.

0.6.1 (still on Keystone 1.13.0) makes a critical hit audible: the shipped `Default_Effects.On_Critical` is now a
private ding for the shooter plus the vanilla crit crunch at the target. An existing `settings.yml` keeps its old
block until it is replaced by hand. Exact trigger release no longer switches off for the whole server when
ViaBackwards or ViaRewind is installed: it is decided per player through ViaVersion (1.21.2+ clients exact, older
ones on the fallback); Geyser or Floodgate still switch it off for everyone. See `documentation/migration.md` §17.

0.6.2 fixes a gun hit leaving a player permanently invulnerable (no fall or mob damage) after dying to an NPC and
respawning: on Paper 1.21 the invulnerable check also reads true for a dead or still-loading player, and the hit
restored that as the real flag. See `documentation/migration.md` §18.

0.6.3 lets another plugin give a bullet something to hit that is neither an entity nor a block: register a
`RayTargetProvider` on the ServicesManager, and a hit on its target fires `WeaponRayTargetHitEvent` and ends the
ray. The event's damage includes a gun's distance drop, as a living target's does. Three changes reach servers
with no provider: a non-living entity hit by a gun (a car) now also loses damage with distance, a blast now reaches
non-living entities, and an Interaction entity no longer stops a shot, a beam or a melee swing. See `documentation/migration.md` §19.

0.7.0 needs Keystone 2.0.0, which stores item tags natively, so NBT-API is no longer a dependency. Items made before
the upgrade keep working. Ammunition is now found, counted and consumed by its `ammo` tag and material instead of by
comparing with a freshly built stack, so old and new ammo both load a weapon, in the same amounts as before. The
upgrade is one-way: back up first. See `documentation/migration.md` §20.

## Package map (as-built, 0.5.1)

```
bartizan-api   org.luckyraven.bartizan.api                    BartizanApi
                                       .ammo                   Ammunition, AmmunitionCatalog
                                       .combat                 CombatEligibility
                                       .event                  WeaponEvent, WeaponShootEvent, WeaponRaytraceImpactEvent,
                                                                WeaponEntityDamageEvent (zone/distance, gate HK), WeaponKillEntityEvent,
                                                                WeaponAssistEvent (gate HK),
                                                                WeaponReloadEvent/Start/Complete, WeaponReloadStageEvent (gate HO),
                                                                WeaponChangeSelectiveFireEvent,
                                                                WeaponChargeLevelEvent, WeaponBeamFireEvent,
                                                                WeaponStatusApplyEvent, WeaponStatusExpireEvent,
                                                                WeaponRayTargetHitEvent (0.6.3)
                                       .item                   WeaponItemApi, AttributeModifiers
                                       .npc                    NpcWeaponFactory, NpcWeaponController
                                       .raytrace                WeaponRaytracer, RaytraceContext, RaytraceRequest, WeaponVisualSpawner,
                                                                RayTargetProvider, RayTarget (0.6.3)
                                       .weapon                 Weapon + 6 subclasses (incl. BeamWeapon), WeaponType, ThrowableType,
                                                                SelectiveFire, WeaponTag, ProjectileType, ProjectileState, WeaponCatalog,
                                                                BodyZone (gate HK), SkinState (gate HJ)
                                       .weapon.dto              27 config records (AmmunitionData, ChargeData, BeamData,
                                                                StatusData, DamageData, DropoffStep, ExplosionData (gate
                                                                HI-a, incl. nested Cluster/Airstrike/Detonation),
                                                                VisualData, BouncyData (gate HI-b), EffectHook (28 hooks,
                                                                incl. On_Block_Hit, the zone hooks and gate HL's
                                                                On_Unequip/On_Hit_Taken), EffectSpec, EffectsData, HudData,
                                                                HandlingData (incl. AttributeEntry), MuzzleOffsetData,
                                                                SkinsData, ReloadStagesData (gate HO), ScopeType (gate HP), ...)
                                       .weapon.durability        DurabilityCalculator
                                       .weapon.modifiers          BlockDamageManager, DamageMath, ExplosionMath, WeaponBlockBreakEvent (BZ-RT-01) + action/*
                                       .weapon.recoil            RecoilManager
                                       .weapon.reload            Reload, ReloadType, InstantReload, NumberedReload
                                       .weapon.spread            SpreadManager
                                       .wearable               Wearable (Attributes/Set/Effects_While_Worn/Effects, gate HL),
                                                                WearableCatalog

bartizan-plugin org.luckyraven.bartizan                       Bartizan, BartizanApiImpl
                                       .ammo                   AmmunitionManager
                                       .bootstrap              BartizanContext, DefaultListenerService
                                       .command(.data|.wearable) WeaponCommand/Give/Get/Info/List/Skin, Ammunition*, Wearable*, DebugCommand, StatsCommand,
                                                                WmImportCommand (gate HM - lives here, not importer.wm, so BartizanContext's
                                                                @CommandHandler scan of org.luckyraven.bartizan.command actually finds it)
                                       .config                 KernelConfig, FilesConfig, WiringConfig, ItemConfig
                                       .configuration(.parser) WeaponAddon, AmmunitionAddon, the 15 YAML section parsers (incl. BeamWeaponParser,
                                                                HudSectionParser, ExplosionSectionParser (gate HI-a), SkinSectionParser (gate HJ))
                                       .effect(.impl)          Effect, EffectContext, EffectRunner + 15 *HookEffect
                                       .file                   BartizanSettings, BartizanMessages, WeaponLoader
                                       .fire                   PluginFireRegistry
                                       .hud                    HudService, HudShotRefreshListener, WeaponPlaceholders, BartizanExpansion, PlaceholderApiSupport
                                       .importer.wm            WmWeaponImporter, WmMechanicsTranslator, WmColorTranslator, WmYamlEmitter,
                                                                WmImportReport, WmItemConverterListener (gate HM; WmImportCommand is in
                                                                .command instead - see that row)
                                       .item                   converters, serializers, refreshers, WeaponItemApiImpl, BartizanItemVocabulary
                                       .listener(.*)           WeaponInteract, ScopeJumpListener, WeaponCraftingListener,
                                                                WeaponSprintListener, BlockDamageUnloadListener (BZ-RT-15),
                                                                death/fire/player/projectile (gains CosmeticTag,
                                                                BZ-RT-18/FA-13)/reload/selective/wearable
                                       .npc                    NpcWeaponControllerImpl, NpcWeaponFactoryImpl
                                       .scope                  SpyglassScopeTask (gate HP: 2-tick isHandRaised poll, unscope-only, owns the scoped-F auto task)
                                       .raytrace               WeaponRaytracerImpl, WeaponShooting, WeaponMuzzle, SteppedProjectileTask,
                                                                ExplosionHandler (gate HI-a, unified AOE explosions), ProjectileMotion,
                                                                BeamRenderer, HitZone, FatalDamageAttribution (BZ-EV-19)
                                       .stats                  StatsService, StatsListener, PlayerStats, WeaponStat
                                       .status                 StatusEffectService, ActiveStatus, StatusListener
                                       .util                   BartizanChatUtil, BlockGroupResolver, EmptyMagSoundGate, PotionEffectParser
                                       .weapon(.action)        WeaponService, WeaponManager, DamageRules, CircumstanceRules,
                                                                GunAction/FullAutoTask/MeleeAction/...,
                                                                ChargeController (shared charge-then-release timer), BeamAction,
                                                                ScopeToggle + GunFireDispatcher (gate HP: the one scope-in/out path and the
                                                                one SINGLE/BURST dispatch + press lock shared by click and scoped-F fire)
                                       .wearable               WearableAddon, WearableService (SetTier, resolveTraitLevels,
                                                                applyInsulatedReduction, onHitTaken), WearableEffectsService
```

`WeaponShooting`, `WeaponMuzzle` and `SteppedProjectileTask` live in `bartizan-plugin`'s `raytrace` package, not
`bartizan-api` — moved there at gate GD once their only external caller (a Gangland NPC combat delegate) became
Bartizan's own `NpcWeaponControllerImpl`. `RaytraceContext` and `WeaponVisualSpawner` stay in `bartizan-api` because
`WeaponRaytracer`'s own signature names them.

## Importing from WeaponMechanics

`/bartizan import weaponmechanics [--dry-run] [--force] [path]` (default `path`: `plugins/WeaponMechanics`)
translates every WM weapon, ammo reference and (where a mapping exists) mechanic into Bartizan YAML under
`plugins/Bartizan/weapon/`, and writes a per-weapon report of what was mapped, approximated, or dropped to
`plugins/Bartizan/import/weaponmechanics-<date>.txt` — nothing disappears silently. `--dry-run` writes only the
report; an existing weapon file is never overwritten without `--force`. Players' existing WM items keep working
without being reissued (`WmItemConverterListener` rebuilds one into its imported equivalent the moment it's next
held/clicked, gated by `settings.yml`'s `Import.Convert_WeaponMechanics_Items`). See
[`documentation/migration.md`](documentation/migration.md#11-moving-off-weaponmechanics-gate-hm) for coverage
details and [`documentation/weapons-roadmap.md`](documentation/weapons-roadmap.md) §6 for the full mapping table.

## Build

```
mvn clean install            # bartizan-plugin/target/Bartizan-0.5.0.jar
mvn clean install -DskipTests
```

Keystone (`org.luckyraven:keystone-*:2.0.0`) must already be installed to `~/.m2` (`mvn clean install` in the
Keystone repo) before this reactor resolves.
