# Mobwright (NeoForge 1.21.1)

Make your own mobs in simple text files: stats, gear, skills, drops and Blockbench models.
No Java needed to add a mob.

**What works now (milestone 1):** custom mobs, skills, drops, Blockbench models and the `/mobwright` commands.
**Planned:** spawners, boss bars and a link to the MagicSpells mod; then NPCs with an in-game editor, skins and
dialogs; then factions and roles; then quests.

---

## 1. Start the game

You need Java 21 and IntelliJ, the same as for MagicSpellsNeo.

1. In IntelliJ choose *File → Open* and pick the `Mobwright` folder. Wait for the progress bar at the bottom.
2. Open the **Gradle** panel (elephant icon, right side), then *Mobwright → Tasks → mod development*, and
   double-click **runClient**.
3. Create a Creative world and type `/mobwright spawn ember_brute`.

## 2. Commands

You need cheats on (or to be an admin on a server).

| Command | What it does |
|---|---|
| `/mobwright spawn <mob> [amount] [x y z]` | Spawns a mob where you stand, or at a position |
| `/mobwright list` | Shows all mobs. Click one to fill in the spawn command |
| `/mobwright reload` | Reads the mob files again and shows any mistakes, with line numbers |

## 3. Where the files are

The first start creates this folder with four example mobs in it:

```
run/config/mobwright/mobs/      ← mob files, ending in .yml
run/config/mobwright/models/    ← Blockbench models
```

In a normal Minecraft install it's `.minecraft/config/mobwright/`. You can make as many `.yml` files as you like.

After changing a **mob file**, type `/mobwright reload`. After changing a **model**, press **F3+T**.

If a mob has a mistake in it, you get a message like this, and the old version of that mob stays in use:

```
goblins.yml line 4 (goblin): there is no option 'helth' here. Did you mean 'health'?
```

## 4. A mob, step by step

```yaml
goblin:                      # the id: small letters, numbers, _ and -
  base: zombie               # the normal mob it behaves like
  name: "&aGoblin"           # & codes are colours, and need the quotes
  health: 15
  damage: 4
  equipment: { hand: stone_sword }
  skills:
    - when: hurt             # WHEN this happens
      if: { chance: 25% }    # IF this is true
      target: attacker       # WHO it affects
      cooldown: 5            # at most once every 5 seconds
      do:                    # WHAT happens, from top to bottom
        - effect: { id: poison, seconds: 3 }
        - sound: entity.goat.screaming.hurt
  drops:
    - { item: emerald, amount: 1-2, chance: 50% }
```

### Mob options

Only `base` is required.

| Option | Meaning |
|---|---|
| `base` | Any normal mob: `zombie`, `wolf`, `iron_golem`... It decides how the mob moves and fights |
| `name`, `show-name` | Name above its head. `show-name: false` only shows it when you look at the mob |
| `health`, `damage`, `armor`, `speed` | A normal zombie has 20, 3, 2 and 0.23. A held weapon adds its own damage on top |
| `knockback-resistance` | From 0 (normal) to 1 (can't be pushed) |
| `follow-range` | How far away it notices you, in blocks |
| `scale` | Size, 1 is normal. Changes the hitbox too |
| `attributes` | Any other game attribute, like `{ generic.step_height: 1 }` |
| `equipment` | `hand`, `offhand`, `head`, `chest`, `legs`, `feet`. Items are written like in `/give` |
| `equipment-drop-chance` | Chance for each worn item to drop. Normally 0 |
| `model` | Name of a Blockbench model, see below |
| `baby`, `glowing`, `silent`, `fire-proof` | `true` or `false` |
| `despawn` | `false` keeps it in the world when everyone is far away |
| `xp` | Like `10` or `5-15`. Only when a player was involved in the kill, as usual |
| `drops` | Replaces the normal drops. Each has `item`, `amount` and `chance` |
| `keep-normal-drops` | `true` gives the normal drops as well |

### Skills

**`when`**

| | |
|---|---|
| `spawn` | It was just created |
| `attack` | It damaged something, also with arrows |
| `hurt` | It took damage and survived |
| `death` | It died |
| `timer` | Again and again. Add `every: 10` for every 10 seconds |

**`if`** (optional, everything in it has to be true)

| | |
|---|---|
| `chance: 30%` | Or `0.3` |
| `health-below: 50%`, `health-above: 50%` | Or a number of health points, like `20` |
| `players-nearby: 10` | A player is within 10 blocks |
| `time: night` | Or `day` |

**`target`**

| | |
|---|---|
| `self` | The mob |
| `attacker` | Who hurt or killed it |
| `target` | Who it just hit, or else who it's chasing |
| `{ players-within: 6 }` | Every player within 6 blocks |

A single action can have its own target, which then counts instead of the skill's:

```yaml
      do:
        - damage: 5
          target: { players-within: 4 }
        - heal: 10
          target: self
```

**`do`**

| Action | Short form | All options |
|---|---|---|
| Damage | `damage: 5` | `amount` |
| Heal | `heal: 5` | `amount` |
| Set on fire | `ignite: 4` | `seconds` |
| Push away | `knockback: 1.5` | `strength` |
| Throw up in the air | `launch: 0.6` | `strength` |
| Potion effect | `effect: poison` | `id`, `seconds` (5), `level` (1), `particles` (true) |
| Chat message | `message: "&cRun, {player}!"` | `text`. `{mob}` and `{player}` are filled in |
| Summon mobs | `summon: goblin` | `mob` (yours or a normal one), `amount` (1), `radius` (2), `max-nearby` (10) |
| Particles | `particles: flame` | `id`, `amount` (20), `spread` (0.5), `speed` (0.02) |
| Sound | `sound: entity.blaze.death` | `id`, `volume` (1), `pitch` (1) |
| Explosion | `explode: 2` | `power`, `fire` (false), `break-blocks` (false) |
| Lightning | `lightning: true` | `damage` (true) |
| Blockbench animation | `animation: slam` | `name` |
| Pause before the next line | `wait: 1` | `seconds` |

Numbers in brackets are used when you leave the option out. The last six actions before `wait` happen at the mob itself
if you don't give a target.

## 5. Blockbench models

1. In Blockbench, make a **Bedrock Entity** model (or a *GeckoLib Animated Model*, if you have that plugin).
2. Export these files into `config/mobwright/models/`, all with the same name:

   | File | Where in Blockbench |
   |---|---|
   | `my_mob.geo.json` | *File → Export → Export Bedrock Geometry* |
   | `my_mob.animation.json` | *Animation → Export Animations* (optional) |
   | `my_mob.png` | Right-click the texture → *Save As* |

3. Write `model: my_mob` in the mob file, then `/mobwright reload` and **F3+T**.

A `.bbmodel` file is Blockbench's own project file. The game can't read it, so it has to be exported.

**Animations with these names play by themselves:** `idle`, `walk`, `attack` and `death`. Blockbench's long names, like
`animation.my_mob.walk`, work too. Any other animation can be played by a skill with `animation: name`.
The game removes a dead mob after one second, so keep `death` shorter than that.

**A bone called `head`** turns to where the mob is looking.

Good to know:

- **Other programs** work if they can export Bedrock geometry (`.geo.json`). Free-form 3D models, like most Blender
  ones, don't: Minecraft models are made of boxes.
- **Multiplayer:** every player needs the model files in their own `config/mobwright/models/`. Without them they see the
  base mob.
- Held items and armor don't show on a custom model yet.
- The ender dragon can't have a custom model.

## 6. Sharing the mod

`gradlew.bat build` makes `build/libs/mobwright-0.1.0.jar`. Players need that file **and**
[GeckoLib](https://modrinth.com/mod/geckolib) for NeoForge 1.21.1, version 4.8 or newer.

There's no license yet, which means "all rights reserved". Pick one before you publish the code.

## 7. For when you look at the code

Start with `MobwrightMod.java`: the comment at the top says what each folder is for.
To add a new skill action, look at the top of `skill/Actions.java`. It's one line in a list plus one small method.

- `gradlew.bat test` runs the automated tests. They start a small Minecraft server in memory and spawn mobs in it.
- `gradlew.bat runVisualCheck` starts the real game, plays through the example mobs by itself and saves pictures in
  `run/visual-check/screenshots`.
