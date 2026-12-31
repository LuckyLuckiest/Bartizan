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
| `Sound` | Every sound of the gun, see "Sounds" below. Old `Sound.…` blocks are still read | Sounds of the class and `sounds.yml` |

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
| `Reload.Action_Bar` | The texts "Reloading...", "Opening..." | Standard |
| `Scope` | `Night_Vision`, `Shoot_Delay_After_Scope`, `Zoom_Stacking`. The zoom level is `Stats.Zoom`. Scope sounds are in "Sounds" | Plain scope |
| `HUD`, `Modifiers`, `Effects`, `Death_Messages` | Extras. The shipped files show them | None |

## Sounds

Every sound of a gun is in one block, `Sound:`, at the root of the gun file. It replaces the old
blocks `Shoot.Sound`, `Throw.Sound`, `Attack.Sound`, `Reload.Sound` and `Scope.Sound`. The old blocks still
work: old files keep their sounds (see [migration.md](migration.md) section 27).

### Where the sounds stand

A gun gets its sounds in three steps. The later step wins, line by line:

1. `plugins/Bartizan/sounds.yml`, the block `Base`. It holds the sounds every gun shares.
2. The block with the name of the gun's `Class` (`Pistol`, `Rifle`, ...). Guns only.
3. The `Sound:` block of the gun file.

A weapon without a `Class` (knives, grenades, beam guns, the flamethrower, the syringe gun) gets only `Base`.
Its file must name its own sounds.

### The moments

A moment is one thing that happens: a shot, a reload step, an empty click. The keys are the same in
`sounds.yml` and in the gun file:

| Moment | When | Who hears it |
|---|---|---|
| `Shot` | The gun fires | The shooter and other players up to 32 blocks away |
| `Action` | The metal of the gun after a shot: slide, bolt or pump | Only you |
| `Middle` | A shot further away | Other players, 32 to 80 blocks. A weapon without `Middle` and `Far` uses `Shot` at every distance |
| `Far` | A shot far away | Other players, 80 blocks to `Heard_Blocks` |
| `Tail` | Echo when the firing stops | Players 0 to 80 blocks away. Rifles, machine gun, shotguns, snipers |
| `Pass` | A bullet flies past you | Each player it passes, from the side it passed |
| `Impact` | A bullet hits somebody | Players near the hit, 16 blocks |
| `Hit` | You hit somebody | Only you |
| `Critical` | A critical hit | Only you |
| `Head` | A headshot | Only you |
| `Armor_Break` | A hit breaks armour | You and the victim |
| `Kill` | You kill somebody | Only you |
| `Empty` | You press the trigger with no round, or the weapon is worn out | Only you |
| `Low_Ammo` | The last quarter of the magazine, at most the last 10 rounds | Only you |
| `Last_Round` | The last round | Only you |
| `Reload_Start` | Reload begins | You, and players 12 blocks away |
| `Reload_Insert` | Each magazine or shell goes in | You, and players 12 blocks away |
| `Reload_End` | The bolt goes back and forward | You, and players 12 blocks away |
| `Aim_In`, `Aim_Out` | Aiming on and off | Only you |
| `Mode` | Change of fire mode | Only you |
| `Equip` | Drawing the gun | Only you |
| `Explode`, `Explode_Far` | An explosion, close and far | Everyone in range |

Beside the moments there are three numbers, all in blocks:

- `Heard_Blocks`: how far the shot is heard. It is not the range of the bullet.
- `Pass_Blocks`: how far from the bullet a player hears the passing snap. 0 means no snap, as for knives and beams.
- `Explode_Heard_Blocks`: how far an explosion is heard.

### One layer

A moment has one or more layers. Each layer is a free name with these keys:

| Key | What it does | Default |
|---|---|---|
| `Sound` | The full Minecraft sound name, for example `ENTITY_FIREWORK_ROCKET_BLAST`. In the layer `Pack`, and only there: the name of the sound in the resource pack | Needed |
| `Volume` | 0 to 1 | 1.0 |
| `Pitch` | 0.5 to 2.0 | 1.0 |
| `After` | Ticks to wait before this layer plays | 0 |

`Sound: none` removes a layer, and `Hit: none` a whole moment. A gun has at most 4 layers for one moment, not counting `Pack`.

```yaml
Sound:
   Shot:
      Bang:
         Pitch: 0.9
```

This changes only the pitch of the bang of the shot. Every other layer stays as it is.

### Change one sound of one gun

Write only the line that changes, under the moment and the layer, in the gun file. The rest comes from
`sounds.yml`. Example: a rifle with a quieter shot:

```yaml
Sound:
   Shot:
      Bang:
         Volume: 0.6
```

If the layer has a `Pack` line, players with the resource pack hear the `Pack` line. So if you change the
`Pitch` of a `Pack` sound, change it too.

### Remove one sound of one gun

Write `Sound: none` on that layer:

```yaml
Sound:
   Reload_Insert:
      Catch:
         Sound: none
```

### Use another class's sounds

Write `Set:` with the class name under `Sound:`. The gun then takes the sounds of that class block
(for example a pistol that sounds like a sniper):

```yaml
Sound:
   Set: Sniper
```

### How far a gun is heard

A shot takes time to reach the ear: one tick (1/20 second) for every 10 blocks. Bullets hit at once, so you
hear the snap of a bullet before the gun. The distance never delays your own sounds. Only the `After` of a layer does.

| Blocks | Delay |
|---|---|
| 8 | none |
| 32 | 0.15 s |
| 80 | 0.4 s |
| 160 | 0.8 s |
| 256 | 1.25 s |

The 10 blocks per tick is a fixed number in the code, not a setting. It is a guess until it is tested.

Loudness falls in a straight line from full at the shooter to 20 percent at the edge of `Heard_Blocks`,
then there is no sound. The sound comes from a point 3 blocks from the listener's head, in the direction of the
shooter. A shooter closer than that is heard where they stand. All gun sounds follow the player's own "Players" slider.

Typical `Heard_Blocks` values: pistol, revolver and flare gun 96; MP5 and shotguns 112; rifles and rocket
launcher 160; minigun and explosions 192; snipers 256.

The police hear guns by their own numbers in `cops.yml`, not by `Heard_Blocks`.

### Players with and without the resource pack

Nine of the 13 guns have a sound in the resource pack (`Pack` lines). Bartizan chooses for each player:

| Server | What players hear |
|---|---|
| With Gangland, resource pack loaded | The pack sounds |
| With Gangland, pack refused, failed or still loading | The Minecraft sounds |
| Bartizan alone, no pack | The Minecraft sounds |
| Another plugin's pack, no Gangland | The Minecraft sounds |

A pack sound is never sent on a guess. A moment without a `Pack` line always plays the Minecraft sounds.

Known limit: Gangland cannot tell resource packs apart. On 1.20.3 and newer, a player who refused Gangland's
pack but took another pack counts as "has the pack".

### Pack_Check

In `settings.yml`:

```yaml
Sounds:
   Pack_Check: auto
```

- `auto` (the default): a player has the pack only when Gangland's pack is loaded.
- `any_pack`: a player has the pack when his client has loaded any resource pack successfully. Use it if you put
  the gun sounds into another plugin's pack.

The shipped `Default_Effects` in `settings.yml` no longer have the sound entries of `On_Critical` and `On_Explode`,
because a sound there replaces the one of the `Sound:` block. An old `settings.yml` still has them; Bartizan leaves
them out as long as nobody changed them.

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

## Attachments

An attachment is a small item that changes one gun. A player puts it on the gun, and the numbers of the gun change
while it is on. Every attachment is one file in `plugins/Bartizan/attachment/`. Bartizan ships five of them.

### Put on and take off

To put one on, pick it up and click the gun with it. The gun must be in your inventory. Left and right click both work.

To take one off, right-click the gun with an empty cursor, or type `/attachments` while you hold the gun. The page
lists the four places. Click a taken place to take its attachment off. It goes into your inventory, so you need a free
slot for it. With a full inventory it stays on the gun.

You cannot put one on or take one off in creative mode, or while the gun is reloading. A gun holds one attachment for
each place. If the place is taken, take the old one off first. The game tells you why when it does not work.

### The four places

| Place | Shipped file |
|---|---|
| `muzzle` | `compensator.yml` |
| `sight` | `red_dot.yml`, `long_scope.yml`, `night_scope.yml` |
| `grip` | `grip.yml` |
| `magazine` | none yet |

### The shipped files

| File (name on the item) | Place | What it does | Guns (gun file names) |
|---|---|---|---|
| `compensator.yml` (Compensator) | muzzle | Recoil times 0.7: the gun kicks 30% less | pistol, mp5, rifle, golden_ak47, steyr_aug, scout, awp |
| `grip.yml` (Grip) | grip | Recoil times 0.8: the gun kicks 20% less | mp5, rifle, golden_ak47, steyr_aug, shotgun |
| `red_dot.yml` (Red dot) | sight | Spread times 0.8: the bullets spread 20% less | pistol, mp5, rifle, golden_ak47, steyr_aug, revolver, shotgun |
| `long_scope.yml` (Long scope) | sight | Zoom plus 1: aiming zooms one step closer | rifle, golden_ak47, steyr_aug |
| `night_scope.yml` (Night scope) | sight | Night vision on while you aim | rifle, golden_ak47, steyr_aug, scout, awp |

### Write your own file

Copy a shipped file, change it, save it, and type `/bartizan reload`. This file has every key:

```yaml
# Brake: a muzzle attachment. Save it as attachment/brake.yml
Information:
   Name: "&eBrake"                        # name on the item (optional; default: the file name)
   Material: IRON_NUGGET                  # the loose item (required); not a block, food, fuel or tool
   Custom_Model_Data: 0                   # look of the loose item, for a resource pack; 0 = none
   Lore:                                  # lines under the name on the item (optional)
      - "&7The gun kicks 10% less."
      - "&8Click a gun with it to put it on."
   Gun_Line: "&7Brake: &fkicks 10% less"  # line on the gun (optional); "" = none
   Gun_Custom_Model_Data: 0               # look of the gun while it is on; 0 = no change
Place: muzzle                             # muzzle, sight, grip or magazine (required)
Fits:                                     # gun file names (required, at least one)
   - pistol
   - rifle
Changes:                                  # the numbers it changes (optional)
   Recoil:
      Multiply: 0.9                       # Set, Multiply or Add; exactly one for each number
```

`Gun_Custom_Model_Data` wins over the skin of the gun. A number above 0 is the look the gun gets while the attachment
is on it.

### The numbers you can change

| Key | What it is | Lowest | Highest |
|---|---|---|---|
| `Damage` | damage of one bullet in the body, up close | 0 | 1000 |
| `Range` | blocks until the bullet ends | 1 | 300 |
| `Head` | times the damage in the head | 0 | 20 |
| `Armor_Piercing` | 0 = armour protects fully, 1 = armour does nothing | 0 | 1 |
| `Fire_Rate` | rounds a minute | 1 | 1200 |
| `Reload_Time` | seconds | 0 | 120 |
| `Aim_Time` | seconds to raise the gun and aim exactly | 0 | 10 |
| `Zoom` | 0 = no zoom | 0 | 5 |
| `Spread` | factor on the whole spread | 0 | 10 |
| `Recoil` | degrees the view goes up with every shot | 0 | 45 |
| `Night_Vision` | only `Set: true` or `Set: false` | | |

Every number starts from the number of the gun. `Spread` starts from 1.

`Zoom` and `Night_Vision` need a gun that can aim. A gun without a scope leaves them out. A spyglass (the scout) has a
fixed zoom, so `Zoom` does nothing on it.

### How the numbers come together

1. Every `Set` replaces the number of the gun.
2. Every `Multiply` multiplies it.
3. Every `Add` adds to it.
4. The result is kept between the lowest and the highest number of the table.

The order of the attachments does not matter. Example: a gun has Recoil 1.0. The compensator is `Multiply: 0.7` and
the grip is `Multiply: 0.8`. Then 1.0 x 0.7 x 0.8 = 0.56, so the gun has Recoil 0.56.

### Keys that do nothing yet

`Magazine`, `Move_Speed`, `Players_Hear`, `Police_Hear`, `Shots` and `Muzzle_Flash` are not used yet. You can keep them
in a file. The console says the line does nothing, and the rest of the file works.

### A mistake in a file

| Mistake | What happens |
|---|---|
| Broken YAML, or `Place`, `Fits`, `Information` or `Material` missing or wrong | The attachment is not loaded |
| A `Material` that is a block, food, fuel or tool, or does not exist on the server | The attachment is not loaded |
| A `Changes` key that is no number (a typo), a number that is not a number, or not exactly one of Set, Multiply or Add | The attachment is not loaded |
| `Night_Vision` with anything but `true` or `false` | The attachment is not loaded |
| An unknown gun name in `Fits` | That gun is left out. The other guns still count |
| `Zoom` or `Night_Vision` on a gun that cannot aim | That gun is left out |
| One of the keys that do nothing yet | A warning. The rest of the file works |
| Two files with the same name (`Long scope.yml` and `long_scope.yml`) | The second one is not loaded |
| A number above its highest or below its lowest | Not an error. The highest or lowest is used |

The console and `/bartizan reload` say which file and which line is wrong.

### Updates of the shipped files

- You never changed a shipped file: it becomes the new version by itself when Bartizan has one.
- You changed it: yours stays. The new version lies beside it as `name.yml.new`. That file is not loaded.
- You deleted it: it stays deleted. To get it back, delete its line in `delivered.txt` in the plugin folder, and restart.
- You deleted every file in `attachment/`: all the shipped files come back at the next start or `/bartizan reload`. To
  have no attachments at all, leave one other file in the folder, for example an empty `none.txt`.

### When a file is gone

A gun keeps the attachment, even when its file is gone. The attachment does nothing while the file is missing. The
place stays taken, and you cannot take the attachment off. The page shows it in red with "Missing on this server. It
comes back with its file." When the file is back, the attachment works again.

### Buying

A gun with an attachment on it is not bought by signs, shops or traders. Take all the attachments off first.

### Commands

- `/attachments`: the page of the gun in your hand. Everyone has it.
- `/bartizan attachment list`: the attachments that are loaded (admin).
- `/bartizan attachment give <player> <name> <amount>`: gives loose attachments (admin). The name is the file name without
  `.yml`.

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
