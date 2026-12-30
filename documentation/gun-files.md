# Gun files

One gun is one file in `plugins/Bartizan/weapon/`. Change a number, save, type `/bartizan reload`.
This page is about guns (files with a `Class` line). Knives, grenades and other weapons work differently.

## The ten-line gun

This is a whole gun:

```yaml
Class: Rifle
Information:
   Name: "&7Ten"
   Material: STICK
Stats:
   Damage: 4
   Magazine: 20
Ammunition:
   Ammo_Type: none
```

Every line you do not write comes from the class (`Rifle` here). `Ammo_Type: none` means endless rounds.

## The whole file

`Class`, `Information.Name` and `Information.Material` must be there. A gun needs no `Category` line.

### Top

| Key | What it does | If missing |
|---|---|---|
| `Class` | `Pistol`, `Smg`, `Rifle`, `Sniper`, `Shotgun`, `Machine_Gun` or `Launcher` | The file is not read as a gun |
| `Information.Name` | Name of the item, `&` colour codes work | The gun is not loaded |
| `Information.Material` | The Minecraft item | The gun is not loaded |
| `Information.Custom_Model_Data` | Number for a resource pack | 0 |
| `Information.Lore` | Text lines under the name | None |
| `Information.Durability.Base` | How much the gun can take | 100 |
| `Information.Durability.Change.On_Shot` | Durability a shot costs | 0 |
| `Information.Drop_Hologram` | Floating name over a dropped gun | true |

### Stats

"From the class" means: see the table of classes below.

| Key | What it does | Unit | Lowest | Highest | If missing |
|---|---|---|---|---|---|
| `Damage` | One bullet in the body. A player has 20 | health points | 0 | 1000 | Class |
| `Damage_Far` | The same bullet at the end of the range | health points | 0 | 1000 | Class share of your `Damage` |
| `Full_Damage_To` | After this the damage falls | blocks | 0 | 300 | Class share of your `Range` |
| `Range` | The bullet ends here | blocks | 1 | 300 | Class |
| `Head` | Damage times this in the head | factor | 0 | 20 | Class |
| `Legs` | Damage times this in legs and feet | factor | 0 | 20 | Class (0.8 in most) |
| `Armor_Piercing` | 0 = armour protects fully, 1 = armour does nothing | share | 0 | 1 | Class |
| `Fire_Rate` | How fast it shoots | rounds a minute | 1 | 1200 | Class |
| `Burst` | Rounds of one burst (burst mode) | rounds | 1 | 100 | 3 |
| `Pellets` | Bullets in one shot | bullets | 1 | 100 | Class (1, Shotgun 8) |
| `Magazine` | Rounds. One piece of ammunition fills it | rounds | 1 | 10000 | Class |
| `Reload_Time` | Time to reload | seconds | 0 | 120 | Class |
| `Reload_One_By_One` | `true`: one round at a time, `Reload_Time` is for one round | true / false | | | Class (only Shotgun is true) |
| `Aim_Time` | Time to raise the gun: after drawing it, and until it aims exactly | seconds | 0 | 10 | Class |
| `Zoom` | 0 = this gun cannot aim | level | 0 | 5 | Class |
| `Move_Speed` | Walking speed while holding it | percent of normal | 10 | 200 | Class |

`Burst`, `Magazine` and `Pellets` are whole numbers. A decimal is rounded. `Zoom` may be a decimal; only its scope level is rounded.

### Stats.Spread (degrees off the crosshair)

1 degree is about 1 block at 57 blocks. See "Spread and recoil".

| Key | What it does | Unit | Lowest | Highest | If missing |
|---|---|---|---|---|---|
| `Standing` | Standing still, not aiming | degrees | 0 | 90 | Class |
| `Sneaking` | Sneaking, not aiming | degrees | 0 | 90 | Class share of your `Standing` |
| `Aiming` | Aiming | degrees | 0 | 90 | Class |
| `Walking` | Added while walking, twice while sprinting | degrees | 0 | 90 | Class |
| `Jumping` | Added in the air or while swimming | degrees | 0 | 90 | Class (4, Sniper 10) |
| `Per_Shot` | Every shot adds this ... | degrees | 0 | 90 | Class |
| `Maximum` | ... up to this ... | degrees | 0 | 90 | Class |
| `Recovery` | ... and after this time without a shot it is gone | seconds | 0 | 60 | Class |

### Stats.Recoil

| Key | What it does | Unit | Lowest | Highest | If missing |
|---|---|---|---|---|---|
| `Up` | The view moves up with every shot | degrees | 0 | 45 | Class |
| `Side` | At most this far left or right | degrees | 0 | 45 | Class share of your `Up` |
| `Push` | Pushes the shooter back | speed | 0 | 0.5 | Class |
| `Power_Up` | Pushes the shooter up | speed | 0 | 0.5 | Class |

### Npc (only police and other computer players)

| Key | What it does | Unit | Lowest | Highest | If missing |
|---|---|---|---|---|---|
| `Rounds` | Rounds for one pull of the trigger, in every fire mode | rounds | 1 | 100 | Class |
| `Pause` | Wait until the next pull | weapon ticks | 1 | 1200 | Class |

An easy computer player waits longer than `Pause`. A hard one waits shorter, but not under 5 ticks (or `Pause`, if that is less).

Computer players shoot with the `Standing` spread. A gun of the class `Sniper` makes them aim, so they use the `Aiming` spread.

### Shoot

| Key | What it does | If missing |
|---|---|---|
| `Trigger` | Which click shoots | `right_click` |
| `Selective_Fire` | Mode of a new gun: `single`, `burst`, `auto` | `single`; `auto` for Smg, Rifle, Machine_Gun |
| `Allowed_Modes` | List. Change mode with sneak + swap hands | `single`; Smg and Rifle all three; Machine_Gun `auto` |
| `Circumstance.Sprinting` | `deny`: no shooting while sprinting | Allowed; `deny` for Rifle, Sniper, Machine_Gun, Launcher |
| `Weapon_Consumed.Consume_On_Shot` | Items of the gun used up per shot | 0 |
| `Weapon_Consumed.Time` | Takes the gun away after this time | Never |
| `Sound.…` | Shot, empty, fly-by and hit sounds. `Default_…` is a Minecraft sound, `Custom_…` a resource pack sound. `Flyby_Range` in blocks | Standard sounds, `Flyby_Range` 3 |

### Shoot.Projectile

| Key | What it does | If missing |
|---|---|---|
| `Type` | Kind of bullet | `BULLET`; Shotgun `SPREAD`, Launcher `ROCKET` |
| `Speed` | Bullet speed | 4 (Sniper 6, Machine_Gun 5, Launcher 3) |
| `Gravity` | How much the bullet drops | 0.1 (see the class) |
| `Drag` | How much it slows down, 0 to 1 | 0 |
| `Particle` | Shows particles | true |
| `Trail` | Particle left behind | None |
| `Visual` | What you see flying (`Type`, `Item`, `Custom_Model_Data`, `Block`) | Firework; fireball for rockets |
| `Bouncy` | Bounce factor: `Default` and one line per block or block group | No bounce |
| `Alive_Ticks` | Longest life of the bullet, 0 = no limit of its own | 0 |
| `Extinguish_In_Water` | Water puts it out | false |
| `Consumed_Amount` | Rounds one shot takes from the magazine | 1 |
| `Fire_Ticks` | Sets the target on fire, 20 = 1 second | 0 |
| `Armor_Damage` | Extra wear on armour | 0 |
| `Knockback` | Push on the target. Any number, also 0, replaces the normal push | Normal Minecraft push |
| `Critical_Hit.Chance` / `.Amount` | Chance in percent / extra damage | 0 |
| `Owner_Immunity` | The shooter cannot hurt himself | false; Launcher true |
| `Ignore_Teams` | Also hurts team members | false |
| `Explosion` | `Damage`, `Radius`, `Shape`, `Exposure`, `Knockback`, `Block_Damage` and more, see `rocket_launcher.yml` | No explosion; Launcher `Damage` 50, `Radius` 6 |

### Other blocks

| Key | What it does | If missing |
|---|---|---|
| `Ammunition.Ammo_Type` | The ammunition, or `none` for endless rounds | Warning, endless rounds |
| `Ammunition.Types` | A list, when the gun takes several. Not together with `Ammo_Type` | |
| `Ammunition.Consume` | Ammunition pieces one reload uses | 1 |
| `Reload.Auto_Reload_When_Empty`, `Reload.Shoot_Delay_After_Reload` | Reload by itself / ticks before the gun can shoot again | See the shipped files |
| `Reload.Sound`, `Reload.Action_Bar` | Reload sounds and the texts "Reloading...", "Opening..." | Standard |
| `Scope` | Sound, `Night_Vision`, `Shoot_Delay_After_Scope`, `Zoom_Stacking`. The zoom level is `Stats.Zoom` | Plain scope |
| `HUD`, `Modifiers`, `Effects`, `Death_Messages` | Extras. The shipped files show them | None |

## The seven classes

| Stats | Pistol | Smg | Rifle | Sniper | Shotgun | Machine_Gun | Launcher |
|---|---|---|---|---|---|---|---|
| Damage | 4.25 | 3 | 3 | 16 | 3 | 2.2 | 100 |
| Damage_Far | 2 | 1.5 | 2 | 14 | 1 | 1.5 | 100 |
| Full_Damage_To | 12 | 10 | 20 | 50 | 6 | 15 | 80 |
| Range | 30 | 25 | 60 | 100 | 18 | 40 | 80 |
| Head | 2.0 | 1.75 | 2.0 | 2.0 | 1.5 | 1.5 | 1.0 |
| Legs | 0.8 | 0.8 | 0.8 | 0.8 | 0.8 | 0.8 | 1.0 |
| Armor_Piercing | 0.1 | 0.1 | 0.4 | 0.5 | 0.1 | 0.25 | 1.0 |
| Fire_Rate | 300 | 800 | 700 | 50 | 70 | 900 | 15 |
| Burst | 3 | 3 | 3 | 3 | 3 | 3 | 3 |
| Pellets | 1 | 1 | 1 | 1 | 8 | 1 | 1 |
| Magazine | 12 | 30 | 30 | 5 | 8 | 100 | 1 |
| Reload_Time | 2.0 | 3.0 | 4.0 | 4.0 | 0.6 | 6.0 | 4.0 |
| Reload_One_By_One | no | no | no | no | yes | no | no |
| Aim_Time | 0.15 | 0.2 | 0.25 | 0.5 | 0.2 | 0.6 | 0.6 |
| Zoom | 1 | 1 | 2 | 3 | 1 | 1 | 1 |
| Move_Speed | 100 | 98 | 94 | 90 | 94 | 75 | 80 |
| Spread Standing | 1.2 | 1.2 | 1.5 | 6.0 | 4.0 | 3.0 | 2.0 |
| Spread Sneaking | 0.9 | 0.9 | 1.1 | 4.5 | 3.0 | 2.3 | 1.5 |
| Spread Aiming | 0.6 | 0.8 | 0.3 | 0.04 | 3.2 | 1.8 | 0.3 |
| Spread Walking | 0.6 | 0.3 | 1.2 | 2.0 | 0.5 | 1.5 | 2.0 |
| Spread Jumping | 4 | 4 | 4 | 10 | 4 | 4 | 4 |
| Spread Per_Shot | 0.25 | 0.08 | 0.12 | 0 | 0 | 0 | 0 |
| Spread Maximum | 1.2 | 1.2 | 1.4 | 0 | 0 | 0 | 0 |
| Spread Recovery | 0.4 | 0.35 | 0.4 | 0 | 0 | 0 | 0 |
| Recoil Up | 0.8 | 0.25 | 0.35 | 4.0 | 4.0 | 0.12 | 6.0 |
| Recoil Side | 0.3 | 0.15 | 0.15 | 0.8 | 0.8 | 0.12 | 1.0 |
| Recoil Push | 0.03 | 0.04 | 0.05 | 0.16 | 0.15 | 0.06 | 0.25 |
| Recoil Power_Up | 0.0001 | 0.0002 | 0.0002 | 0.001 | 0.0006 | 0.0003 | 0.001 |
| Npc Rounds | 1 | 1 | 2 | 1 | 1 | 3 | 1 |
| Npc Pause | 5 | 5 | 5 | 3 | 11 | 5 | 10 |

The class values are inside the jar. You cannot change them; write the line in your gun file instead.

## How damage is worked out

In this order:

1. **Distance.** Up to `Full_Damage_To` the bullet does `Damage`. After that it falls in a straight line to `Damage_Far` at `Range`.
2. **Body part.** Head: times `Head`. Legs and feet: times `Legs`. Body and arms: no change.
3. **Critical hit**, if it happens: plus `Critical_Hit.Amount`.
4. **Armour**, less of it with `Armor_Piercing`.
5. **Wearables** of the target.
6. `Modifiers.Flat_Damage` of the gun.
7. The damage percent of the server settings.

The result is never below 0. Each pellet is counted on its own.

Example, Pistol: 4.25 in the body up to 12 blocks, 8.5 in the head. At 30 blocks 2 in the body.

## Spread and recoil

**Spread** is how far off the crosshair a bullet can go. Every shot picks a random point inside that circle, more often
near the middle. It is worked out like this:

1. Start with `Standing`, or `Sneaking` when you sneak.
2. While you aim, it moves to `Aiming`. It is fully there after `Aim_Time`.
3. In the air add `Jumping`. Else, when walking add `Walking` (twice when sprinting).
4. Add what the last shots built up: `Per_Shot` each, at most `Maximum`, gone after `Recovery` seconds.

In a vehicle only the aiming counts.

**Recoil** moves the view after every shot: `Up` degrees up, and a random bit left or right, at most `Side`.
Sneaking makes it 30 percent smaller.

## What the item shows

The item has six bars and a magazine line. A bar has 20 marks: green marks are the score, out of 100. Each score is kept
between 0 and 100, and a bar always shows at least one green mark.

| Bar | Score |
|---|---|
| Damage | 100 × √(Damage × Pellets ÷ 20). The square root keeps small bullets readable |
| Fire rate | 100 × Fire_Rate ÷ 1200. A burst counts with its pause of two rounds: × Rounds ÷ (Rounds + 2) |
| Range | 100 × Range ÷ 120 |
| Accuracy | 100 ÷ (1 + degrees × the spread multiplier of the gun). The degrees are `Aiming` for a gun that aims, else `Standing` |
| Control | 100 − 10 × Recoil × the larger of 2 and Fire_Rate ÷ 60 |
| Mobility | 100 − 2.5 × (100 − Move_Speed) |

The words of every line are the texts under `Gun_Item` in `message_en.yml`. A text set to `""` is hidden: `Aimed: ""`
hides the `(aimed)` after Accuracy.

**See the numbers in the game:** `/bartizan weapon info <gun>` prints the numbers of a gun. `/bartizan reload` shows
problems in the gun files in chat.

## A wrong number

A wrong number never breaks a gun. The console says which file, which line and what is used instead.

| You wrote | Used |
|---|---|
| Not a number (`Damage: three`) | The number of the class |
| Too high | The highest value |
| Too low | The lowest value |
| Not `true`/`false`, `yes`/`no`, `on`/`off` | The value of the class |
| A value where a block is needed (`Spread: 3`) | The block of the class |
| `Full_Damage_To` larger than `Range` | Kept, but the damage never falls |

A wrong `Class` name, or a gun with `Category: gun` and no `Class`, is not loaded. The message lists the classes.
A key the plugin does not know is reported.

## How files update themselves

This is about the files in `weapon/` that come with Bartizan. `delivered.txt` in the plugin folder remembers how each
file looked when it was delivered. So the plugin knows if you changed it. Line endings do not count.

| Your file | What happens |
|---|---|
| You never changed it | It becomes the new one |
| You changed it, and Bartizan has a new version | Yours stays. The new one lies beside it as `name.yml.new`. The console lists up to 8 differences |
| You changed it, Bartizan has nothing new | Nothing |
| You deleted it | It stays deleted. To get it back, delete its line in `delivered.txt` and restart |
| It has the old layout (before 0.7.6) | It is renamed to `name-old.yml` (or `name-old (1).yml`) and the new file takes its place |
| You deleted every file in `weapon/` | All the shipped files come back at the next start |

`name-old.yml` and `name.yml.new` are not loaded. Your own gun files are never touched, except that no one updates them.
