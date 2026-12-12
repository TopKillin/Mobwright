# Mobwright (NeoForge 1.21.1)

Make your own mobs and NPCs: stats, gear, skills, drops, dialogs, skins and Blockbench models.
Mobs are simple text files. NPCs can also be changed in the game. No Java needed.

**What works now:** custom mobs, skills, drops, Blockbench models, boss bars, spawners, mobs that cast spells from
the MagicSpells mod, and NPCs with an in-game editor, skins and dialogs.
**Planned:** factions and roles; then quests.

---

## 1. Start the game

You need Java 21 and IntelliJ, the same as for MagicSpellsNeo.

1. In IntelliJ choose *File → Open* and pick the `Mobwright` folder. Wait for the progress bar at the bottom.
2. Open the **Gradle** panel (elephant icon, right side), then *Mobwright → Tasks → mod development*, and
   double-click **runClient**.
3. Create a Creative world and type `/mobwright spawn ember_brute` or `/mobwright npc place old_tom`.

## 2. Commands

You need cheats on (or to be an admin on a server).

| Command | What it does |
|---|---|
| `/mobwright spawn <mob> [amount] [x y z]` | Spawns a mob where you stand, or at a position |
| `/mobwright list` | Shows all mobs. Click one to fill in the spawn command |
| `/mobwright reload` | Reads the files again and shows any mistakes, with line numbers |
| `/mobwright spawner place <spawner> [x y z]` | Puts an invisible spawner where you stand, or at a position |
| `/mobwright spawner remove` | Removes the closest spawner, up to 16 blocks away |
| `/mobwright spawner list` | Shows all spawners in this world. Click one to fill in a teleport command |
| `/mobwright npc create <id>` | Makes a new NPC where you stand and opens the editor |
| `/mobwright npc place <id>` | Puts an NPC where you stand, looking the same way as you |
| `/mobwright npc edit <id>` | Opens the editor. Shift + right-clicking the NPC in Creative does the same |
| `/mobwright npc remove` | Removes the closest NPC, up to 6 blocks away. Its file stays |
| `/mobwright npc list` | Shows all NPCs. Click one to fill in the place command |

## 3. Where the files are

The first start creates this folder with examples in it:

```
run/config/mobwright/mobs/      ← mob files, ending in .yml
run/config/mobwright/spawners/  ← spawner files, also .yml
run/config/mobwright/npcs/      ← NPC files. The in-game editor writes these
run/config/mobwright/skins/     ← skins for NPCs, 64x64 PNG files
run/config/mobwright/models/    ← Blockbench models
```

In a normal Minecraft install it's `.minecraft/config/mobwright/`. You can make as many `.yml` files as you like.

> **Started the mod before spawners existed?** Your `mobs/examples.yml` is still the old one, because the mod never
> changes files you may have edited. Delete the `mobs` folder to get the new examples.

After changing a **mob, spawner or NPC file**, type `/mobwright reload`. After changing a **model or skin**, press **F3+T**.

If a mob has a mistake in it, you get a message like this, and the old version of that mob stays in use:

```
mobs/goblins.yml line 4 (goblin): there is no option 'helth' here. Did you mean 'health'?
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
| `boss-bar` | `true`, or the options below |

**Boss bar:** `boss-bar: { title: "&cThe Boss", color: red, segments: 10, range: 32, darken-sky: true }`. You can leave out
any of them. The title is normally the mob's name. Colors are pink, blue, red, green, yellow, purple and white.
`segments` can be 1, 6, 10, 12 or 20. Players within `range` blocks see the bar.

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
| Give items | `give: bread` | `item`, `amount` (1). Only for players |
| Run a command | `command: "give @s bread"` | `run`. `@s` is the target. It has the same rights as a command block |
| Cast a MagicSpells spell | `cast-spell: fireball` | `spell`, `power` (1). See "Spells" below |
| Summon mobs | `summon: goblin` | `mob` (yours or a normal one), `amount` (1), `radius` (2), `max-nearby` (10) |
| Particles | `particles: flame` | `id`, `amount` (20), `spread` (0.5), `speed` (0.02) |
| Sound | `sound: entity.blaze.death` | `id`, `volume` (1), `pitch` (1) |
| Explosion | `explode: 2` | `power`, `fire` (false), `break-blocks` (false) |
| Lightning | `lightning: true` | `damage` (true) |
| Blockbench animation | `animation: slam` | `name` |
| Pause before the next line | `wait: 1` | `seconds` |

Numbers in brackets are used when you leave the option out. The last six actions before `wait` happen at the mob itself
if you don't give a target.

### Spells from the MagicSpells mod

If MagicSpellsNeo is installed too, mobs can cast any spell from its files:

```yaml
    - when: timer
      every: 6
      target: target          # the one it's fighting
      do:
        - cast-spell: fireball
```

- The mob turns to its target and then casts like a player would. Spells that work around the caster, like a shockwave,
  happen around the mob. For healing or protecting itself, use `target: self`.
- Mobs don't need mana, and the spell's own cooldown doesn't count for them. Use `cooldown` or `every` in the skill.
- With `when: attack`, always add a `cooldown`. A spell that flies and hits something counts as an attack too, so without
  one it would keep casting.
- A few spells only make sense for players, such as ones that open a menu. They do nothing.
- Without MagicSpellsNeo everything else still works, and `/mobwright reload` tells you which lines are skipped.

## 5. Spawners

Describe a kind of spawner in `config/mobwright/spawners/`, type `/mobwright reload`, stand where you want it and type
`/mobwright spawner place goblin_camp`.

```yaml
goblin_camp:
  mob: goblin
  every: 20
  amount: 1-2
  max-alive: 4
```

| Option | Meaning |
|---|---|
| `mob` | One of your mobs or a normal one |
| `mobs` | Use this instead for a mix: `{ goblin: 3, zombie: 1 }` gives three goblins for every zombie |
| `every` | Seconds between spawns (30) |
| `amount` | How many at a time (1) |
| `max-alive` | How many can be alive at once (1) |
| `radius` | How far from the spawner they appear, in blocks (3) |
| `players-within` | It only works while a player is this close (32) |
| `time` | `night` or `day`. Leave it out for always |

- The wait only counts while there's room for another mob. With `max-alive: 1` and `every: 600`, a boss comes back ten
  minutes **after it was killed**.
- The file says what a spawner does. Where spawners stand is saved in each world, so two worlds can use the same files.
- Give bosses `despawn: false`. Otherwise the game may remove them when nobody is near, and the spawner makes a new one.

## 6. NPCs

Type `/mobwright npc create guard`. A new NPC appears where you stand, and its editor opens. To change it later, be in
Creative and **Shift + right-click** it. Point at any box to see what it's for.

| Tab | What's there |
|---|---|
| **Look** | Name, a second line under it, skin, Blockbench model, size |
| **Gear** | What it holds and wears |
| **Behaviour** | Looking at players, walking around, whether it can be hurt |
| **Dialog** | What it says and what you can answer |

**Save** writes it to the file and changes every copy of that NPC in the world right away. If something is wrong, the
editor says what, and nothing is saved.

**Skins:** put a 64x64 PNG in `config/mobwright/skins/`, then press **Find new files** in the editor. Or fill in the name
of a Minecraft player to use their skin.

**Dialogs** are pages. A talk begins at the page called `start`. Every answer goes to another page or ends the talk, and
can run a command. Without answers there's just a *Goodbye* button. Players can press 1, 2, 3... to answer.

### The same in a file

```yaml
guard:
  name: "&cGate guard"
  title: "&7Open from dawn to dusk"
  skin: guard
  equipment: { hand: iron_sword, chest: chainmail_chestplate }
  wander: 5
  dialog:
    start:
      text: Halt, {player}! What do you want?
      answers:
        - text: Something to eat
          go-to: food
        - text: Nothing
    food:
      text: Fine. Take this and move along.
      answers:
        - text: Thanks
          do:                      # any action from the skills list. It happens to the player
            - give: { item: bread, amount: 2 }
```

| Option | Meaning |
|---|---|
| `name`, `title` | The name and the second line under it |
| `skin` | A file in the skins folder, without `.png` |
| `player-skin` | Or the name of a player |
| `slim` | `true` for skins with narrow arms (the Alex model) |
| `model`, `scale`, `equipment` | The same as for mobs |
| `look-at-players` | Turns its head to you (`true`) |
| `wander` | How many blocks it walks around its place (0, it stands still) |
| `can-be-hurt`, `health` | Normally nothing can hurt it (`false`, 20) |
| `dialog` | Pages, or just one line: `dialog: Nice weather today!` |

- An answer can do more than run a command, like `give` or `cast-spell`, but that can only be written in the file.
  The editor shows *(see file)* for those and leaves them alone.
- When you save in the editor, `#` comments **inside** that NPC are lost. The rest of the file stays as it was.
- To move an NPC, remove it and place it again.
- Only admins can edit NPCs. An answer's command runs for anyone who clicks it, so think about what it can do.

## 7. Blockbench models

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
- **Multiplayer:** every player needs the model and skin files in their own `config/mobwright/` folder. Without them they
  see the base mob, or a normal skin.
- Held items and armor don't show on a custom model yet.
- The ender dragon can't have a custom model.

## 8. Sharing the mod

`gradlew.bat build` makes `build/libs/mobwright-0.1.0.jar`. Players need that file **and**
[GeckoLib](https://modrinth.com/mod/geckolib) for NeoForge 1.21.1, version 4.8 or newer.

There's no license yet, which means "all rights reserved". Pick one before you publish the code.

## 9. For when you look at the code

Start with `MobwrightMod.java`: the comment at the top says what each folder is for.
To add a new skill action, look at the top of `skill/Actions.java`. It's one line in a list plus one small method.

- `gradlew.bat test` runs the automated tests. They start a small Minecraft server in memory and try out mobs and NPCs in it.
- `gradlew.bat runVisualCheck` starts the real game, plays through the example mobs by itself and saves pictures in
  `run/visual-check/screenshots`. If the MagicSpellsNeo project is next to this one and has been built, it also tries
  some spells. Add `-Ponly=npcs` to check only the NPCs.
