# Mobwright (NeoForge 1.21.1)

**Download:** get the newest jar from [Releases](https://github.com/TopKillin/Mobwright/releases) and put it in your `mods`
folder. You need Minecraft 1.21.1 with [NeoForge](https://neoforged.net) 21.1.150 or newer. On a server, the server and every
player need the same version. Then make a world with cheats on, type `/mobwright wand`, and right-click with it.

Make your own mobs and NPCs: stats, gear, skills, drops, dialogs, skins and Blockbench models.
Mobs are simple text files. NPCs can also be changed in the game. No Java needed.

**What works now:** custom mobs with skills, boss phases, projectiles, minions, their own behaviour and threat; shared
skills; drops, Blockbench models, boss bars and spawners; mobs that appear in the world by themselves; shared drop tables and rewards for everyone who helped; mobs that cast spells from the Spellwright mod;
factions and reputation; a wand to make and change mobs and NPCs in the game; and NPCs with skins, dialogs and jobs: traders, guards, followers, and workers
who farm, cut trees, mine, carry things and build houses.
**Later:** quests, leaders and settlements.

---

## 1. Start the game

This is for running the mod from its code. To just play, use the download above. You need Java 21 and IntelliJ.

1. In IntelliJ choose *File → Open* and pick the `Mobwright` folder. Wait for the progress bar at the bottom.
2. Open the **Gradle** panel (elephant icon, right side), then *Mobwright → Tasks → mod development*, and
   double-click **runClient**.
3. Create a Creative world and type `/mobwright wand`. Right-click with it to see all mobs and NPCs.

### The wand

You also find it in the Creative menu under *Tools & Utilities*. Only people who may use commands can use it.

| Right-click | What happens |
|---|---|
| the air | Opens the manager: all your mobs and NPCs, with buttons to make, edit, copy, place and delete them |
| the ground | Places the one you chose with **Use wand** in the manager, or the one you made last |
| one of your mobs or NPCs | Opens its editor |
| an ordinary mob, also from another mod | Makes your own version of it |
| one of your mobs or NPCs, holding Shift | Removes it from the world. Its file stays |

**Delete** in the manager takes something out of its file, but keeps the text in `config/mobwright/deleted/`. To bring it
back, move that file to `mobs/` or `npcs/` and type `/mobwright reload`.

## 2. Commands

You need cheats on (or to be an admin on a server), except for `/mobwright reputation`.

| Command | What it does |
|---|---|
| `/mobwright wand` | Gives you the wand |
| `/mobwright manager` | Opens the list with all mobs and NPCs, without the wand |
| `/mobwright edit <mob>` | Opens the editor of a mob |
| `/mobwright spawn <mob> [amount] [x y z]` | Spawns a mob where you stand, or at a position. Normal mobs and those from other mods work too |
| `/mobwright list` | Shows all your mobs. Click one to fill in the spawn command |
| `/mobwright list <mod>` | Shows all mobs from another mod, or from Minecraft itself: `/mobwright list minecraft` |
| `/mobwright reload` | Reads the files again and shows any mistakes, with line numbers |
| `/mobwright spawning` | Shows which spawn rules work where you stand, and what's wrong for the others |
| `/mobwright spawner place <spawner> [x y z]` | Puts an invisible spawner where you stand, or at a position |
| `/mobwright spawner remove` | Removes the closest spawner, up to 16 blocks away |
| `/mobwright spawner list` | Shows all spawners in this world. Click one to fill in a teleport command |
| `/mobwright patrol add <route>` | Adds a point to a patrol route where you stand, looking the way you look. See "Patrols" |
| `/mobwright patrol assign <route>` | The closest mob, up to 6 blocks away, walks this route from now on |
| `/mobwright patrol stop` | The closest patrolling mob stops |
| `/mobwright patrol wait <route> <seconds>` | How long they stand still at every point (2) |
| `/mobwright patrol loop <route> <true or false>` | `true`: from the last point straight to the first. `false`: back the way they came |
| `/mobwright patrol remove <route>` | Deletes a route |
| `/mobwright patrol list` | Shows all routes in this dimension. Click one to fill in a teleport command |
| `/mobwright npc create <id>` | Makes a new NPC where you stand and opens the editor |
| `/mobwright npc place <id>` | Puts an NPC where you stand, looking the same way as you |
| `/mobwright npc edit <id>` | Opens the editor. Shift + right-clicking the NPC in Creative does the same |
| `/mobwright npc remove` | Removes the closest NPC, up to 6 blocks away. Its file stays |
| `/mobwright npc list` | Shows all NPCs. Click one to fill in the place command |
| `/mobwright task build <building> [turn] [materials] [x y z]` | Asks builders to make a building, with you in the middle of it. See "Workers" |
| `/mobwright task dig <from> <to>` | Asks miners to take away everything between two corners |
| `/mobwright task bring <item> <amount> <chest>` | Asks haulers to bring something to the chest at this position |
| `/mobwright task list` | Shows what has to be done, and what's missing for it. Click a task to remove it |
| `/mobwright task remove <number>` | Takes a task off the list |
| `/mobwright building save <name> <from> <to>` | Saves everything between two corners as a building |
| `/mobwright building list` | Shows all buildings |
| `/mobwright reputation` | Shows what every faction thinks of you. Everyone can use this one |
| `/mobwright reputation <player>` | The same for someone else |
| `/mobwright reputation <player> set <faction> <value>` | Changes it. Use `add` instead of `set` to add or take away |

## 3. Where the files are

The first start creates this folder with examples in it:

```
run/config/mobwright/mobs/      ← mob files, ending in .yml
run/config/mobwright/skills/    ← skills that any mob can use
run/config/mobwright/drops/     ← drop tables that several mobs can use
run/config/mobwright/natural-spawns/  ← where mobs appear by themselves
run/config/mobwright/factions/  ← factions
run/config/mobwright/spawners/  ← spawner files, also .yml
run/config/mobwright/npcs/      ← NPC files. The in-game editor writes these
run/config/mobwright/buildings/ ← buildings that builders can make
run/config/mobwright/skins/     ← skins for NPCs, 64x64 PNG files
run/config/mobwright/models/    ← Blockbench models
```

In a normal Minecraft install it's `.minecraft/config/mobwright/`. You can make as many `.yml` files as you like.

> **Used an older version before?** Your `mobs/examples.yml` is still the old one, because the mod never changes files
> you may have edited. Delete the `mobs` and `npcs` folders to get the new examples. If you made something yourself in
> them, move that out first.

After changing any **`.yml` file**, a **model** or a **skin**, type `/mobwright reload`.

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

### In the game

Press **New mob** in the manager (or right-click an ordinary mob with the wand), give it an id and choose its base. Point
at any box to see what it's for. Empty boxes show in grey what it has now.

| Tab | What's there |
|---|---|
| **Look** | Base, name, Blockbench model, size, baby, glowing |
| **Stats** | Health, damage, armor, speed and so on |
| **Gear** | What it holds and wears, and how often that drops |
| **Goals** | What it does. Press **Change it** to add to what it does now, or to leave things out |
| **Targets** | Its faction, and who it attacks |
| **Drops** | XP, and what it drops |
| **Boss** | The boss bar |
| **Senses** | Stealth: how it sees and hears, see "Stealth" |
| **Skills** | What it does when something happens. See below |

**Save** also changes the ones that are already in the world, except for their base. If something is wrong, the editor says
what, and nothing is saved. If you change the file yourself, type `/mobwright reload` **before** you open the editor, or
its **Save** puts back the old text.

**Skills in the editor.** Press **Add skill** and choose when it happens. The skill editor has two tabs:

- **When, if and who**: when it happens, whether only once, the cooldown in seconds, its target, and conditions
  (**Add condition**). Every part has a list to choose from that says what it is; point at a box to see more.
- **What it does**: the actions, from top to bottom. **Add action** picks one, **Use a shared skill** one from
  `config/mobwright/skills`. Each line can have its own target, otherwise it uses the skill's. **^** moves a line up.

The boxes take what you'd write in the file, without the outer `{ }`, like `id: slowness, seconds: 5`. A box turns red
while it can't be read. Put text with `&` or a comma in quotes. **Done** goes back to the mob; press **Save** there.
Parts the editor doesn't know show as "(see file)", and stay as they are.

### Mobs from other mods

Everywhere you can write the name of a normal mob, you can also use one from another mod: as `base`, as what an NPC
`looks-like`, in spawners, and so on. Put the name of the mod in front of it, like `base: othermod:pirate`. To find
those names, type `/mobwright list` in the game and click the mod.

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
| `equipment` | `hand`, `offhand`, `head`, `chest`, `legs`, `feet`. Items are written like in `/give`, or use one of yours |
| `equipment-drop-chance` | Chance for each worn item to drop. Normally 0 |
| `model` | Name of a Blockbench model, see below |
| `baby`, `glowing`, `silent`, `fire-proof` | `true` or `false` |
| `despawn` | `false` keeps it in the world when everyone is far away |
| `xp` | Like `10` or `5-15`. Only when a player was involved in the kill, as usual |
| `drops` | Replaces the normal drops. Each has `item`, `amount` and `chance`. More in "Drops and rewards" |
| `drops-for`, `min-damage-share`, `show-damage` | Who gets the drops, see "Drops and rewards" |
| `keep-normal-drops` | `true` gives the normal drops as well |
| `boss-bar` | `true`, or the options below |
| `faction` | Whose side it's on, see "Factions" |
| `rank` | Its rank in its faction, 1 (a foot soldier, the default) to 5 (the leader). Mobwright doesn't use it; mods like Worldwright send higher ranks to bigger places |
| `goals`, `targets`, `threat` | Its behaviour, see "Behaviour" |
| `level`, `max-level`, `per-level`, `level-from`, `per-player` | How strong it gets, see "Levels and scaling" |
| `rides`, `followers` | What it rides, and the pack that comes with it, see "Riders and packs" |
| `senses` | It has to see or hear players before it attacks them, see "Stealth" |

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
| `kill` | It killed something |
| `fight`, `calm` | It started, or stopped, chasing someone |
| `alert` | It spotted a player. Only for mobs with `senses`. `other` is the player |
| `interact` | A player right-clicked it |
| `signal` | Another mob sent a signal. Add `signal: charge` for the one called charge |
| `timer` | Again and again. Add `every: 10` for every 10 seconds |

Add `once: true` to a skill that should happen only one time in the mob's life.

**`if`** (optional, everything in it has to be true)

| | |
|---|---|
| `chance: 30%` | Or `0.3` |
| `health-below: 50%`, `health-above: 50%` | Or a number of health points, like `20` |
| `target-health-below: 30%` | The same for whoever it's fighting |
| `target-within: 4`, `target-beyond: 8` | Whoever it's fighting is closer, or further away, than this |
| `sees-target: true`, `fighting: true` | Nothing is in the way; it's chasing someone |
| `players-nearby: 10` | A player is within 10 blocks |
| `minions-below: 3` | It has fewer than 3 living minions |
| `level-above: 3`, `level-below: 5` | Its level, see "Levels and scaling". For a player: their XP level |
| `phase: angry` | Or several: `[angry, furious]`. See "Boss phases" |
| `has-effect: strength` | It has this potion effect |
| `on-fire`, `in-water`, `raining`, `sneaking` | `true` or `false` |
| `by-player: true` | It was a player who hit it, killed it, clicked it and so on |
| `class: fire_mage`, `job-level: { miner: 10 }`, `magic-level: 5` | The player has this in Spellwright, see [Classes and jobs](#classes-and-jobs-from-spellwright) |
| `spotted: true` | A mob: it has spotted someone. A player: a mob with senses has spotted them. `false` for the opposite |
| `biome: plains` | Or several, or a group like `"#is_forest"` |
| `time: night` | Or `day` |
| `not: { phase: angry }` | None of these is true |
| `any: { on-fire: true, raining: true }` | At least one of these is true |

**`target`**

| Who | |
|---|---|
| `self` | The mob |
| `attacker` | Who hurt or killed it |
| `target` | Who it just hit, or else who it's chasing |
| `other` | Whoever else is involved: who it killed, who clicked it, who sent the signal |
| `nearest-player` | Up to 64 blocks away |
| `top-threat`, `everyone-fighting` | Who did the most damage; everyone who is fighting it |
| `minions`, `master` | Mobs it summoned; the mob that summoned it |
| `{ players-within: 6 }` | Also `mobs-within`, `all-within`, `allies-within`, `enemies-within` |
| `{ in-front: 5 }` | Everyone in front of it, up to 5 blocks |

| Places | |
|---|---|
| `{ looking-at: 20 }` | The mob, player or block it looks at, up to 20 blocks away. Mostly for items |
| `{ ahead: 4 }` | The spot 4 blocks in front of it |
| `{ ring: 5, amount: 8 }` | 8 spots in a circle, 5 blocks away |
| `{ random-spots: 6, amount: 4 }` | 4 spots somewhere within 6 blocks |

Only the actions marked with * work on places. Add `limit: 2` to affect at most two, and `pick` to say which:
`nearest` (normal), `farthest`, `weakest` or `random`. For example `{ players-within: 12, limit: 1, pick: random }`.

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
| Pull closer | `pull: 1` | `strength` |
| Throw up in the air | `launch: 0.6` | `strength` |
| Potion effect | `effect: poison` | `id`, `seconds` (5), `level` (1), `particles` (true) |
| Remove an effect | `remove-effect: poison` | `id`, or `all` |
| Chat message | `message: "&cRun, {player}!"` | `text`. `{mob}`, `{player}` and `{level}` are filled in |
| Big text on the screen | `title: "&cPhase two"` | `text`, `subtitle`, `seconds` (3) |
| Give items | `give: bread` | `item`, `amount` (1). Only for players |
| Take items away | `take: stick` | `item`, `amount` (1). Only from players, and not in Creative |
| Run a command | `command: "give @s bread"` | `run`. `@s` is the target. It has the same rights as a command block |
| Cast a Spellwright spell | `cast-spell: fireball` | `spell`, `power` (1). See "Spells" below |
| Change reputation | `reputation: 5` | `amount`, `faction` (the mob's own) |
| Make it more of a threat | `threat: 50` | `amount`. See "Behaviour" |
| Something that lasts | | `aura`, see below |
| Can't be hurt for a while | `invulnerable: 3` | `seconds` |
| Change stats | `stats: { speed: 0.3 }` | `health`, `damage`, `armor`, `speed`... as in the mob file |
| Change gear | `equip: { hand: iron_axe }` | `hand`, `offhand`, `head`, `chest`, `legs`, `feet` |
| Make a mob disappear | `vanish: true` | `particles` (true). Without drops |
| Hide from mobs | `hide: 5` | `seconds`. Mobs with senses can't see or hear the player; those who fought them search |
| A noise there * | `noise: 1` | `loudness`. 1 is a broken block. Mobs with senses come to look, without suspecting anyone |
| Shoot something * | | `projectile`, see below |
| Show a model, item or block * | | `show-model`, see "Models as effects" below |
| Jump there * | `leap: 1` | `strength`, `height` (0.4) |
| Teleport there * | `teleport: behind` | `where`: `near`, `behind` or `at` |
| Summon mobs * | `summon: goblin` | `mob` (yours or a normal one), `amount` (1), `radius` (2), `max-nearby` (10) |
| Particles * | `particles: flame` | `id`, `amount` (20), `spread` (0.5), `speed` (0.02), `bone` |
| Sound * | `sound: entity.blaze.death` | `id`, `volume` (1), `pitch` (1) |
| Explosion * | `explode: 2` | `power`, `fire` (false), `break-blocks` (false) |
| Lightning * | `lightning: true` | `damage` (true) |
| Ask for a building * | `build: cottage` | `building`, `turn` (0), `materials` (true). See "Tasks and buildings" |
| Use a shared skill * | `skill: ice_nova` | `id`. See "Shared skills" |
| Use one of several * | `random-skill: [ice_nova, roar]` | `ids` |
| Blockbench animation | `animation: slam` | `name` |
| Go to another phase | `phase: angry` | `name` |
| Send a signal | `signal: charge` | `name`, `range` (16) |
| Pause before the next line | `wait: 1` | `seconds` |

Numbers in brackets are used when you leave the option out. Summon, particles, sound, explosion, lightning, shared
skills, take, aura, invulnerable, stats, equip, vanish and remove-effect happen to the mob itself if you don't give a target.

**Projectiles** fly until they hit someone, a wall, or the end of their range. Without a target they fly where the mob or
player is looking:

```yaml
        - projectile:
            particle: snowflake   # what it looks like
            speed: 16             # blocks per second
            range: 24
            homing: 0.1           # 0 flies straight, 1 can't be dodged
            hit:                  # happens to whoever it hits
              - damage: 4
            end:                  # happens where it stops
              - explode: 1
```

More options: `size` (0.4, how close it has to come), `gravity` (0), `pierce: true` to fly on through whoever it hits,
and `amount` with `spread` (degrees between them) to shoot several at once, and `bone` (see "Hands, and things on the body").

**Auras** repeat something on a target: `aura: { seconds: 6, every: 1, do: [ damage: 1 ], end: [ explode: 1 ] }`.

### Models as effects

A projectile can be a Blockbench model, or any item or block:

```yaml
        - projectile:
            model: ember_orb        # from config/mobwright/models
            particle: small_flame   # the trail. Leave it out for none
            bright: true
            hit: [ damage: 5 ]
        - projectile: { item: iron_axe, spin: 720, hit: [ damage: 6 ] }
```

`show-model` puts one somewhere for a while, like ice coming out of the ground or a crystal floating above a boss:

```yaml
        - show-model: { model: ice_spikes, animation: rise, seconds: 2, scale: 1.5 }
        - show-model: { item: amethyst_shard, seconds: 10, height: 2.3, spin: 90, follow: true }
          target: self
```

| Option | Meaning |
|---|---|
| `model` or `item` | What it looks like. `item` can also be a block |
| `scale` | 1 is normal. A block is then as big as a real one |
| `spin` | Degrees per second. 360 is once around |
| `spin-around` | `forward`, `side` (like a thrown axe) or `up`. If you leave it out it takes what fits best |
| `bright: true` | Glows in the dark, but doesn't light up the world |
| `animation` | Of the model. Otherwise a projectile plays `fly` or `idle`, and `show-model` plays `show` or `idle` |
| `seconds` (2), `height` (0) | Only `show-model`: how long, and how many blocks above the target |
| `follow: true` | Only `show-model`: it moves along with the target, and disappears with it |

- They're only to look at. The damage comes from the other actions, and `size` still says how close a projectile has to come.
- In Blockbench, the front is north. A projectile turns around the middle of its model. `show-model` stands where the
  floor of the grid is.
- With `show-model`, an animation that isn't set to loop stays at its last frame. So end it with the model shrinking or
  sinking away if it shouldn't just disappear.
- `config/mobwright/models/effects` has two to try: `ember_orb` and `ice_spikes`. You get them the first time you start this version.

### Shared skills

A skill you want to use more than once goes in `config/mobwright/skills/`. It looks the same, but has no `when`:

```yaml
ice_nova:
  cooldown: 4
  do:
    - particles: { id: snowflake, amount: 10 }
      target: { ring: 4, amount: 16 }
    - damage: 4
      target: { players-within: 4 }
    - effect: { id: slowness, seconds: 4, level: 3 }
      target: { players-within: 4 }
```

Any mob can now use `- skill: ice_nova`. Shared skills can use other shared skills too.

### Levels and scaling

A mob can have a level. Each level above 1 adds to its stats, so the same goblin can be weak near home and tough far away.

```yaml
goblin:
  base: zombie
  name: "&7[{level}] &aGoblin"   # {level} shows its level
  health: 20
  damage: 3
  level: 1-3                     # or just 2
  max-level: 20
  per-level:                     # added for each level above 1
    health: 10%                  # a part of the 20 above, or a number like 2
    damage: 0.5
    xp: 20%                      # more XP
    drops: 10%                   # more of its own drops
  level-from:                    # the world raises the level
    distance: 300                # +1 for every 300 blocks from the world's spawn point
    depth: 20                    # +1 for every 20 blocks below sea level
    days: 5                      # +1 for every 5 days the world has been played
    difficulty: 1                # +1 on Normal, +2 on Hard
```

`per-level` takes `health`, `damage`, `armor`, `speed`, `knockback-resistance`, `follow-range`, `scale`, `xp` and `drops`.
A spawner or spawn rule with `level: 5-8` decides the starting level instead of the mob's file; `level-from` still adds to it.

**Bosses for groups:** `per-player: { health: 50%, damage: 10%, range: 32 }` adds this for each player more than one
within `range` blocks when it spawns. Four players fighting the boss give it two and a half times its health.

Skills can check the level with `if: { level-above: 3 }` or `level-below`, and messages can say `{level}`.

### Riders and packs

```yaml
goblin_chief:
  base: zombie
  rides: goblin_wolf                       # one of yours or a normal mob
  followers: { mob: goblin, amount: 2-4 }  # or mobs: { goblin: 3, goblin_archer: 1 }
```

`followers` also takes `radius` (3), how far from the leader they appear. Followers stay near their leader, walk back
when they get more than 10 blocks away, and attack whoever the leader fights. A mount can have its own mount and
followers can have their own followers, but only three deep. How a mob on a mount moves depends on the mount: a pig or
spider walks by itself, as usual.

### Stealth

Normally a mob notices you whenever you're in its follow range. Give it `senses` and it has to see or hear you first:

```yaml
temple_guard:
  base: vindicator
  senses: true        # or with options:
  # senses: { sight: 16, angle: 120, hearing: 12, notice: 1.5, loses-sight: 3, search: 10, alarm: 12, sneak-attack: 2, sneak-shot: 2 }
```

| Option | Meaning |
|---|---|
| `sight` | How many blocks away it sees you in daylight (16) |
| `angle` | How wide it looks, in degrees (120). 360 sees all around. Right behind it (2.5 blocks) it still notices you, unless you sneak and don't bump into it |
| `hearing` | How far it hears a broken block (12). Steps are quieter, running is louder, sneaking is silent. Walking, running and landing on wool or carpet is silent too, even if the fall hurts, and so is placing or breaking those |
| `notice` | Seconds until it spots you at the edge of its sight (1.5). Closer is faster |
| `loses-sight` | Seconds it still knows where you are after you got out of its sight (3). Lower makes it easier to get away |
| `search` | Seconds it searches for you after losing you (10) |
| `alarm` | Friends this many blocks away join in when it spots you (12): the same faction, the same pack, or the same kind of mob. Through walls it reaches half as far |
| `sneak-attack` | Damage times this when you hit it before it spotted you (2). `1` for bosses that can't be surprised |
| `sneak-shot` | The same for arrows and other things you shoot or throw (the same as `sneak-attack`). Lower makes players come closer |

What it sees gets less in the dark, when you sneak, when you're invisible, and when you stand in leaves or tall grass.

- A **?** over its head means it saw or heard something. It grows and turns orange as it gets closer to spotting you.
  It walks over to have a look.
- A red **!** means it spotted you. It attacks, and tells its friends.
- An orange **?** means it lost you and searches where it last saw you. After `search` seconds it gives up.
- Arrows and snowballs that land somewhere make a noise there, so you can lure guards away.
- Kill one with a single hit before it spots you, and it can't warn anyone. But friends who see it fall come to look.

Make a smoke bomb item with `hide`, or a noise maker with `noise`. The **Senses** tab in the editor has the same options, except `loses-sight` and `sneak-shot`.

### Patrols

Let mobs walk a route, so players can learn when it's safe to sneak past:

1. Walk to where the route starts, look the way the guard should look, and type `/mobwright patrol add gate`.
2. Do the same at every other point.
3. Stand next to a mob and type `/mobwright patrol assign gate`.

A route with only one point is a guard post: the mob stands there and looks that way. Patrolling mobs stop for a fight or a
noise and go on with their route afterwards. If they can't reach a point for 10 seconds, they try the next one. They don't
open doors unless that kind of mob can, and they never despawn.

Several mobs can walk the same route. Routes are saved in the world, not in the files. It works for normal mobs too, but not
for NPCs, mobs that don't walk like slimes, or villagers, piglins and others that plan their own day. Mobs from a spawner
have to be assigned one by one.

### Boss phases

A phase is just a name that the mob remembers, also when the world is saved. Every mob begins in the phase `normal`.
Skills with `if: { phase: ... }` then only work in that phase:

```yaml
frost_king:
  base: stray
  name: "&bFrost King"
  health: 120
  boss-bar: true
  despawn: false
  threat: true
  skills:
    - when: timer
      every: 6
      if: { phase: normal, fighting: true }
      do:
        - skill: ice_nova
    - when: hurt
      if: { health-below: 50% }
      once: true
      do:
        - phase: furious
        - invulnerable: 3
        - summon: { mob: stray, amount: 3, radius: 5 }
        - title: "&bYou will freeze!"
          target: everyone-fighting
    - when: timer
      every: 3
      if: { phase: furious, fighting: true }
      do:
        - skill: ice_nova
```

### Behaviour

Normally a mob behaves like its `base`. You can replace what it does (`goals`) and who it attacks (`targets`). Put the
most important first. If you write only one of the two lists, the other stays like the normal mob's.

```yaml
wolf_rider:
  base: zombie
  goals: [swim, leap: 0.5, melee: 1.2, stay-near-home: 20, stroll, look-at-players]
  targets: [attackers, players, mobs: [sheep, pig]]
```

**To add something and keep what the mob already does, put `base` in the list.** It stands for everything the normal mob
does. What you write before it is more important than that, and what you write after it is only done when the mob has
nothing else to do. This is also how you build on a boss from another mod without losing its own attacks:

```yaml
angry_captain:
  base: "othermod:captain"
  goals: [leap: 0.5, base]           # jumps at you, and fights like always
  targets: [base, villagers]         # attacks whoever it normally does, and villagers too
  skills:                            # skills always come on top, so they don't need this
    - when: hurt
      if: { chance: 20% }
      target: self
      do: [ effect: { id: strength, seconds: 5 } ]
```

| Goal | Option | |
|---|---|---|
| `base` | | Everything the normal mob does. Also works in `targets` |
| `swim` | | Doesn't sink. Almost every mob needs it |
| `melee` | `speed` (1) | Runs to its target and hits it. Works for peaceful mobs too |
| `shoot` | `range` (15), `every` (2), `speed` | For mobs that can shoot. Skeletons have to hold a bow |
| `keep-distance` | `blocks` (8), `speed` | Backs off when its target comes too close |
| `leap` | `strength` (0.4) | Jumps at its target |
| `avoid-players` | `blocks` (8), `speed` | Runs from players |
| `panic` | `speed` (1.4) | Runs around when it's hurt |
| `follow-master` | `blocks` (6), `speed` | Stays near the mob that summoned it |
| `stay-near-home` | `blocks` (16) | Doesn't go far from where it appeared |
| `stroll`, `look-at-players`, `look-around` | | What mobs do when they're bored |

Targets: `attackers`, `top-threat`, `players`, `faction-enemies`, `monsters`, `animals`, `villagers`, `masters-target`
and `mobs: [zombie, goblin]`. `monsters` are also the ones from other mods.

**Threat:** with `threat: true` the mob attacks whoever did the most damage to it, instead of whoever came first.
The action `threat: 100` makes someone more of a threat, and a negative number less.

A few mobs, like piglins, wardens, villagers and goats, think in a different way. `goals` and `targets` don't work well
for them, so pick another `base`.

### Spells from the Spellwright mod

If Spellwright (called MagicSpells before 0.1.0-beta.8) is installed too, mobs and NPCs can cast any spell from its files and its Spell Forge:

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
- **In the editor**, press **Add spell** on the Skills tab of a mob or an NPC: choose a spell, and then when it's cast. Inside a
  skill, **Cast a spell** or the **v** next to `cast-spell` does the same. Those you made in the Spell
  Forge come first. **Spell Forge...** in that list opens the Forge, and **Edit** opens a forged spell. When you close the
  Forge you're back in the skill, with everything still there.
- **Forged spells and players:** the same spell works for you and for your mobs. With *Affects* on "creatures", yours hits
  creatures, and a mob's also hits players and whoever the mob is after. This needs Spellwright 0.1.0-beta.8 or newer. With an
  older one, set it to "anyone".
- **Your models in the Forge:** a Projectile there can carry a **model** from `config/mobwright/models` too. Set *Carries* to
  "model". This needs Spellwright 0.1.0-beta.5 or newer.
- Without Spellwright everything else still works, and `/mobwright reload` tells you which lines are skipped.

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
| `level` | The level of its mobs, like `5` or `3-6`. See "Levels and scaling" |
| `leash` | How far its mobs may go, in blocks. Further away they stop chasing and walk back; much further, or stuck, they're put back |
| `leash-heal` | `true` heals them fully while they're brought back, so they can't be dragged away and worn down |
| `effects` | What players see and hear when mobs come, see below |

A spawner can also have all the conditions of a spawn rule (see the table in the next part): `biomes`, `weather`,
`light`, `moon`, `difficulty`, `min-days`, `structures`, `max-in-world` and so on. It waits while one isn't met.

**Effects** work for spawners and spawn rules:

```yaml
  effects:
    particles: portal             # or { id: portal, amount: 60 }
    sound: entity.evoker.prepare_summon
    message: "&5Something is coming through..."
    message-range: 32             # who gets the message (32 blocks)
    warning: 3                    # particles for 3 seconds first, then the mobs come
```

- The wait only counts while there's room for another mob. With `max-alive: 1` and `every: 600`, a boss comes back ten
  minutes **after it was killed**.
- The file says what a spawner does. Where spawners stand is saved in each world, so two worlds can use the same files.
- Give bosses `despawn: false`. Otherwise the game may remove them when nobody is near, and the spawner makes a new one.

### Mobs that appear by themselves

Spawners stand in one place. With a rule in `config/mobwright/natural-spawns/`, mobs come all over the world. A rule works
in one of two ways. This one brings new mobs, somewhere between 24 and 56 blocks from a player:

```yaml
goblin_pack:
  mob: goblin
  every: 45
  chance: 20%
  group: 2-4
  biomes: [plains, "#is_forest"]
  time: night
```

And this one turns 10% of the normal zombies that the world makes into goblins. Zombies from eggs, commands and spawners
stay zombies:

```yaml
goblins_for_zombies:
  mob: goblin
  replaces: zombie
  chance: 10%
```

| Option | Meaning |
|---|---|
| `mob`, `mobs` | The same as for spawners |
| `replaces` | One or more normal mobs. Leave it out to bring new mobs |
| `chance` | How often a try works, or which part of the normal mobs is replaced (100%) |
| `every` | Seconds between two tries for each player (30). Not with `replaces` |
| `group` | How many come together (1). Not with `replaces` |
| `max-nearby` | No more come if this many are within 64 blocks (4). Not with `replaces` |
| `biomes`, `not-biomes` | Names of biomes, or groups like `"#is_forest"` |
| `worlds` | `overworld`, `the_nether`, `the_end`, or one from a mod or data pack |
| `where` | `surface` (under the open sky), `underground`, `water` or `anywhere` |
| `min-height`, `max-height` | The height (Y) you see with F3 |
| `time`, `weather` | `night` or `day`; `rain` or `clear` |
| `light` | From 0 to 15. Monsters need 0-7 if you don't write anything, other mobs don't care |
| `distance-from-spawn` | At least this many blocks from the world's spawn point |
| `moon` | One or more of `full`, `waning-gibbous`, `last-quarter`, `waning-crescent`, `new`, `waxing-crescent`, `first-quarter`, `waxing-gibbous` |
| `difficulty` | One or more of `peaceful`, `easy`, `normal`, `hard` |
| `min-days`, `max-days` | The day the game counts (F3 shows it as "Day"), starting at 0 |
| `structures` | Only inside one: `village_plains`, or a group like `"#village"`. Also from other mods |
| `max-in-world` | No more if there are already this many of these mobs in all loaded worlds together |
| `level`, `effects` | The same as for spawners |

Nothing is coming? Go to a place where it should work and type `/mobwright spawning`. It tells you what's wrong for each
rule. New mobs never appear on Peaceful (if they're monsters) or when the game rule `doMobSpawning` is off.

## 6. Custom items

Your own items come from a separate mod: [Itemwright](https://github.com/TopKillin/Itemwright). Install it next to Mobwright and:

- use the id of an item everywhere one is asked for: drops, equipment, `give`, trades. For example
  `drops: [ { item: thunder_axe, chance: 5% } ]`. If a normal item has the same name, write `itemwright:thunder_axe`
- items can use the skills from this README, with `do:`

```yaml
healing_wand:
  item: stick
  skills:
    - when: use                  # right-click
      cooldown: 10
      target: self
      do:
        - heal: 6
```

In skills of items, "it" is whoever uses the item. `target` is who you just hit, or else who you look at.
`take: healing_wand` uses one up. `phase`, `threat`, `animation`, `stats`, `equip` and `vanish` only work for mobs.
Mobs that hold or wear such an item use its skills too.

> **Made items with Mobwright beta 5 or older?** They're not lost. Install Itemwright, and the first start copies your files
> from `config/mobwright/items/` to `config/itemwright/items/`. Items in your worlds keep working. Without Itemwright they stay
> what they look like, but without skills. `/mobwright item give` is now `/itemwright give`.

## 7. Drops and rewards

Several mobs can use the same drops. Put them in `config/mobwright/drops/`:

```yaml
goblin_loot:
  - { item: emerald, chance: 50%, looting: 10% }
  - { table: goblin_treasure, chance: 5% }
goblin_treasure:
  pick: 1-2
  drops:
    - { item: gold_ingot, amount: 3-6, weight: 5 }
    - { item: diamond_axe, weight: 1 }
    - { nothing: true, weight: 2 }
```

and write `drops: [ { table: goblin_loot } ]` in a mob. You can mix tables and items.

| Option | Meaning |
|---|---|
| `item` or `table` | What drops. A `table` is another list of drops |
| `amount` | Like `2` or `1-3` (1). For a table: how many times it's used |
| `chance` | How likely it is (100%) |
| `looting` | This much is added to the chance for every level of Looting (0%) |
| `if` | Conditions, the same as for skills. "It" is the mob that died |
| `weight`, `nothing` | Only with `pick`, see below |

Without `pick`, every line has its own chance, so you can get all of them or none. With `pick: 1` you always get one line,
and the `weight` says how likely each is compared to the others. The same line can be picked twice.

**Rewards for everyone:** normally the first one to grab the drops has them. For bosses, write this in the mob:

```yaml
  drops-for: each-player      # everyone who fought gets their own drops. Others can't pick those up
  min-damage-share: 5%        # you must have done this much of the damage
  show-damage: true           # tells everyone who fought how much they did
```

With `each-player` there are no drops if no player hurt it.

## 8. Factions

A faction is a group of mobs and NPCs. Make them in `config/mobwright/factions/`, and write `faction: town` in a mob or
NPC to make it a member. Members of the same faction don't fight each other and help each other. Enemies attack on sight.

```yaml
town:
  name: "&aTownsfolk"
  enemies: bandits
bandits:
  name: "&cBandits"
  start: -60
```

| Option | Meaning |
|---|---|
| `name` | What players see |
| `enemies` | One or more factions. It's enough to write it on one side |
| `start` | The reputation of new players, from -100 to 100 (0) |
| `hostile-below` | With less than this, a player is attacked (-50) |
| `friendly-from` | From here on a player is a friend (50) |
| `on-hurt`, `on-kill` | What changes when a player hurts (-5) or kills (-20) a member |
| `on-enemy-kill` | What changes when a player kills one of its enemies (0) |

**Every player has a reputation with every faction.** It stays after dying. A mob in a faction leaves players alone until
their reputation is too low, even if its `base` is a zombie. NPCs don't talk to players who are their enemy.

## 9. NPCs

Type `/mobwright npc create guard`. A new NPC appears where you stand, and its editor opens. To change it later, be in
Creative and **Shift + right-click** it, or use the wand. Point at any box to see what it's for.

| Tab | What's there |
|---|---|
| **Look** | Name, a second line under it, skin, Blockbench model, looking like another mob, size |
| **Gear** | What it holds and wears |
| **Behaviour** | Looking at players, walking around, whether it can be hurt |
| **Role** | Its faction and its job: trader, guard, follower or worker |
| **Dialog** | What it says and what you can answer |

**Save** writes it to the file and changes every copy of that NPC in the world right away. If something is wrong, the
editor says what, and nothing is saved.

**Skins:** put a 64x64 PNG in `config/mobwright/skins/`, then press **Find new files** in the editor. Or fill in the name
of a Minecraft player to use their skin.

**Looking like another mob:** the button next to *Looks like* shows every mob in the game, also those from other mods.
Search for one, click it, and press **Choose**. The NPC gets its look, but not its sounds or abilities. Everything
else (dialog, job, faction) works as always. Mobs with random clothes get other ones for every NPC you place. It holds what that mob normally holds, unless you give it something else under **Gear**.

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
| `looks-like` | Any mob, like `iron_golem` or `othermod:pirate`. It goes before the skin, but a `model` goes before this |
| `model`, `scale`, `equipment` | The same as for mobs |
| `look-at-players` | Turns its head to you (`true`) |
| `wander` | How many blocks it walks around its place (0, it stands still) |
| `can-be-hurt`, `health` | Normally nothing can hurt it (`false`, 20) |
| `faction` | See "Factions" |
| `rank` | The same as for mobs |
| `role` | Its job, see below |
| `dialog` | Pages, or just one line: `dialog: Nice weather today!` |
| `keep-distance` | How many blocks it stays from who it fights, for casting spells (0: it walks up and hits, at most 16) |
| `skills` | The same as the [skills of mobs](#skills), but without `when: alert`. See below |

- An answer can be only for some players: `min-reputation: 50` or `max-reputation: 0`, with the NPC's faction.
- Or only for some classes and job levels, see [Classes and jobs](#classes-and-jobs-from-spellwright).
- An answer can do more than run a command, like `give` or `cast-spell`, but that can only be written in the file.
  The editor shows *(see file)* for those and leaves them alone.
- The editor only rewrites the options you changed. `#` comments inside those are lost, all others stay.
- To move an NPC, remove it and place it again.
- Only admins can edit NPCs. An answer's command runs for anyone who clicks it, so think about what it can do.

### Skills of NPCs

NPCs can do everything mobs can: cast spells, shoot, heal, summon. A guard that's also a wizard:

```yaml
wizard:
  name: "&dMirna"
  role: { type: guard, damage: 2 }
  can-be-hurt: true
  keep-distance: 8          # doesn't run up to monsters
  skills:
    - when: timer
      every: 4
      target: target          # the one it's fighting
      do: [ cast-spell: fireball ]
    - when: interact
      target: other           # who clicked it
      do: [ heal: 4 ]
```

**Add spell** in the editor sets `keep-distance` for you when the NPC holds nothing. An NPC only fights if it's a guard or a follower. One that can't be hurt never uses `when: hurt` or `when: death`. In the
game, use the **Skills** tab of the NPC editor.

### Jobs

**A trader** sells things in the normal trading window. To let it *buy* something, sell emeralds for it.

```yaml
baker:
  name: "&eMira"
  role:
    type: trader
    restock: 20                   # minutes until things with a limited stock are back
    friend-discount: 25%          # for friends of its faction
    trades:
      - { item: 3 bread, price: 1 emerald }
      - { item: 1 emerald, price: 20 wheat }
      - { item: cake, price: [3 emerald, milk_bucket], stock: 2 }
      - { item: golden_carrot, price: 2 emerald, reputation: 20 }
```

Without a dialog, the shop opens right away. With one, the answer *What do you sell?* is added to the first page. Change
its text with `answer: Show me your bread`. The stock is shared by all players.

**A guard** protects the place where it stands: `role: guard`, or
`role: { type: guard, damage: 4, range: 16, monsters: true }`. It attacks enemies of its faction, and ordinary monsters
unless you write `monsters: false`. Afterwards it walks back. Give it a sword or a bow under `equipment`. Guards leave
creepers alone, except when they have a bow. Monsters from other mods count too. Some of those may be on your side, and
then you can write `ignores: [othermod:soldier, zombie]`.

**A follower** can be hired: `role: { type: follower, price: 5 emerald, time: 10, fights: true, damage: 3 }`. It comes
with the player for `time` minutes (0 is forever), fights with them, and then goes home. Click it to let it wait or to
send it home early. It doesn't follow through portals.

Guards and followers normally can't be hurt, like all NPCs. With `can-be-hurt: true` they can die, and then they're gone.

### Classes and jobs from Spellwright

With Spellwright 0.1.0-beta.10 or newer, NPCs look at the class, the job levels and the magic level of a player:

```yaml
fire_master:
  name: "&6Ignis"
  dialog:
    start:
      text: "Welcome, %player:class%."
      answers:
        - { text: I want to learn about fire, needs: { not: { class: any } }, do: [ command: ms class set @s fire_mage ] }
        - { text: Teach me more, needs: { class: fire_mage, magic-level: 10 }, go-to: secret }
        - { text: Goodbye }
    secret: "Then listen..."
tool_seller:
  name: Greta
  role:
    type: trader
    trades:
      - { item: iron_pickaxe, price: 5 emerald }
      - { item: diamond_pickaxe, price: 20 emerald, needs: { job-level: { miner: 15 } } }
```

`needs` works for an answer, for one trade, and under `role` for a whole shop or for who can hire a follower. Others don't see that answer or trade.

| Under `needs` (all of it has to be true) | The player |
|---|---|
| `class: fire_mage` | Has this class or subclass. Or one of several: `[fire_mage, cleric]`. `any` is everyone who has a class |
| `job-level: { smith: 10 }` | Has at least this level in a job, or in all of several |
| `magic-level: 5` | Has at least this magic level |
| `not: { class: fire_mage }` | None of these is true |

The names are the ids in Spellwright's `classes.yml`, so your own classes and jobs work too.

**In the editor** there's a button next to every answer and trade that says **all** or **some**. Click it to choose. On the Role tab it's **Who can buy** or
**Who can hire it**.

Under `if` in skills and drops the first three are conditions of their own. They look at the player who hit, killed or clicked the mob, or who it's fighting:

```yaml
drops:
  - { item: blaze_rod, if: { class: fire_mage } }
  - { item: bone, if: { not: { class: fire_mage } } }
```

In the skills of an item from Itemwright they look at whoever uses it. Without Spellwright, or with its classes or jobs switched off, none of this is checked.

### Workers

A worker looks around its place for things to do, walks there, does them, and brings what it got to a chest. Try it:
place a chest, and next to it `/mobwright npc place farmhand`, with a field nearby.

```yaml
farmhand:
  name: "&aWim"
  equipment: { hand: iron_hoe }
  role:
    type: worker
    jobs: [farmer, gatherer]
    range: 16
    time: day
```

One worker can have several jobs. The first one is the most important.

| Job | What it does by itself | Option |
|---|---|---|
| `farmer` | Harvests what's ripe and plants it again. Fills empty farmland with seeds from the chest | |
| `lumberjack` | Cuts down whole trees and plants new ones. Leaves houses made of logs alone | |
| `miner` | Mines ores it can see. It doesn't look through stone, and stays away from lava | `miner: [coal_ore, "#iron_ores"]` for only these blocks |
| `gatherer` | Picks up what lies on the ground | `gatherer: [stick, apple]` for only these items |
| `hauler` | Empties the chests with this name into its own | `hauler: Mine` |
| `builder` | Nothing. It only works on tasks | |

A job with an option gets its own line:

```yaml
    jobs:
      - hauler: Mine
      - miner: [coal_ore, iron_ore]
```

| Option | Meaning |
|---|---|
| `jobs` | See above |
| `range` | How many blocks around its place it works (16, at most 32) |
| `storage` | The name of the chests it uses. Without it: any chest, barrel or shulker box in its range |
| `time` | `day`, `night` or `always` (always) |
| `speed` | 2 is twice as fast (1) |
| `answer` | What players say to hear what it's doing (*How is the work going?*) |

- **To name a chest**, rename it in an anvil before you place it.
- **Not working? Click it.** It tells you what's wrong, for example that its bags are full or what it needs.
- It works with the tool in its hand, if that's the right one. Otherwise it works as if it had an iron one.
- Two workers never do the same thing. They only work while a player is near enough for that part of the world to be loaded.
- What it carries is never lost. If it dies or you remove it, it drops everything.
- They also work when the game rule `mobGriefing` is off. You put them there on purpose, after all. Mods that protect
  land can still stop them.

### Tasks and buildings

Some work has to be done only once, like building a house. That goes on a list, and **every worker with the right job who
lives within 64 blocks helps**: builders build, miners dig, haulers bring things.

`/mobwright task build cottage` asks for the example cottage, with you in the middle of it. Its floor takes the place of
the ground you stand on. Sparks show where it will be, so you can still remove it with `/mobwright task remove` if that's
wrong. The builder needs the blocks in its chest. `/mobwright task list` shows what's missing.

- Add `90`, `180` or `270` to turn it: `/mobwright task build cottage 90`
- Add `false` after that to build it without needing any blocks: `/mobwright task build cottage 0 false`
- Builders clear away earth, stone and plants. Anything else might be yours, so they leave it and tell you it's in the way.

**Your own buildings:** build it once, look at two opposite corners with F3 on, and type
`/mobwright building save my_house <x y z> <x y z>`. Include the floor. Things inside chests and texts on signs aren't
saved. It can be 64 blocks long, wide and high. Files made with Minecraft's own structure blocks (`.nbt`) work too.

**From a dialog or skill:** the action `build: cottage` puts a building where its target is. With options:
`build: { building: cottage, turn: 90, materials: false }`. The carpenter in `npcs/workers.yml` does this when you ask.

### Codes in texts

Codes like `%player:health%` turn into a real value. They are the same ones as in Spellwright and Itemwright. They work in what
NPCs say and the answers, in `message`, `title` and `command` actions, in the `title` of a boss bar and in the `message` of a spawner:

```yaml
dialog: "You look tired, %player:name%. Only %player:mana:0% mana left?"
boss-bar: { title: "&cThe King  %caster:health:0%/%caster:max-health%" }
```

`%player:...%` is whoever reads it, `%caster:...%` the mob or NPC it comes from, and `%target:...%` whoever that is fighting or
talking to. A boss bar is the same for everyone, so it has no `player`, and the message of a spawner only has `player`.

Start with who it's about, then what to show. A number can end with how many decimals you want: `%player:health:0%`.

| After `player:`, `caster:` or `target:` | It becomes |
|---|---|
| `name`, `health`, `max-health`, `world`, `x`, `y`, `z`, `xp-level` | As you'd expect. `xp-level` is 0 for mobs |
| `level`, `faction` | The level of a mob, and the name of its faction |
| `reputation` | Only with `player:`. What the faction of the mob or NPC thinks of them |
| `mana`, `max-mana`, `magic-level` | From Spellwright |
| `class`, `subclass`, `job-level:miner` | From Spellwright 0.1.0-beta.10 or newer |
| `rank:fireball`, `cooldown:fireball` | The mastery rank of a spell, and the seconds until it's ready. From Spellwright |
| `resource:heat`, `max-resource:heat` | Another resource from Spellwright's `config.yml` |

Variables of Spellwright, like `%var:souls%`, work too. The magic ones need Spellwright 0.1.0-beta.9 or newer.
A mistake is shown when you type `/mobwright reload`.

The short ones, like `{player}`, still work.

## 10. Blockbench models

1. In Blockbench, make a **Bedrock Entity** model (or a *GeckoLib Animated Model*, if you have that plugin).
2. Export these files into `config/mobwright/models/`, all with the same name:

   | File | Where in Blockbench |
   |---|---|
   | `my_mob.geo.json` | *File → Export → Export Bedrock Geometry* |
   | `my_mob.animation.json` | *Animation → Export Animations* (optional) |
   | `my_mob.png` | Right-click the texture → *Save As* |

3. Write `model: my_mob` in the mob file, then `/mobwright reload`.

A `.bbmodel` file is Blockbench's own project file. The game can't read it, so it has to be exported.

### Animations

Animations with these names play by themselves. Blockbench's long names, like `animation.my_mob.walk`, work too.

| Name | When | If the model doesn't have it |
|---|---|---|
| `idle` | Standing still | Nothing moves |
| `walk`, `run` | Walking, and going fast | `run` looks like `walk`, `walk` like `idle` |
| `swim`, `fly`, `sit` | In water, in the air (flying mobs only), riding something | `swim` looks like `walk`, the others like `idle` |
| `attack` | Hitting someone | |
| `hurt` | Being hit, if it isn't doing something else | |
| `spawn` | It was just spawned by this mod | |
| `talk` | An NPC says something in a dialog | |
| `work` | A worker does something | `attack` |
| `death` | Dying. The game removes it after one second, so keep this shorter | It falls over |

Does your model use other names, or do you want some variation? Say so in the mob or NPC file:

```yaml
my_mob:
  base: zombie
  model: my_mob
  animations:
    walk: stomp              # play "stomp" while it walks
    attack: [slash, stab]    # one of these each time
    hurt: none               # nothing
```

Any other animation can be played by a skill with `animation: name`.

### Hands, and things on the body

- **A bone called `head`** turns to where the mob is looking.
- **Bones called `right_hand` and `left_hand`** hold the mob's items. Put the *pivot point* of the bone where the hand
  is. It can be an empty group inside the arm, so it moves along.

With `attach` you can put things on any bone:

```yaml
  attach:
    right_hand: { item: golden_sword, scale: 1.4 }             # only looks: it isn't really holding it
    back: { item: shield, rotate: [0, 180, 0], move: [0, 4, -3] }
    tail: hand                                                 # whatever it holds, but in its tail
    head: [ head, { particle: flame, move: [0, 10, 0] } ]      # its hat, and fire on top
    left_hand: none                                            # nothing here
```

| Option | Meaning |
|---|---|
| `item` | An item, or what the mob has in one of its slots: `hand`, `offhand`, `head`, `chest`, `legs`, `feet` |
| `particle` | Instead of an item: particles that keep coming from there |
| `scale` | 1 is normal |
| `rotate` | In degrees: [forward, around, sideways] |
| `move` | In pixels: [to its right, up, forward] |

Armor shows as an item there, not as if it's worn. That's fine for blocks and heads, but a helmet looks flat.

**Skills can start at a bone** too. Use `bone` in a `projectile` or `particles`:

```yaml
- projectile: { particle: flame, bone: right_hand, hit: [ damage: 5 ] }
- particles: { id: smoke, bone: head }
```

They start where the bone is when the mob stands still, so the middle of a big swing can be a bit off. Mobs without a
model have `head`, `body`, `right_hand` and `left_hand`.

Good to know:

- **Other programs** work if they can export Bedrock geometry (`.geo.json`). Free-form 3D models, like most Blender
  ones, don't: Minecraft models are made of boxes.
- **Multiplayer:** players get the models and skins from the server by themselves when they join, and after
  `/mobwright reload`. They're kept in the `mobwright-cache` folder of their game, so that happens only once. One file can
  be 8 MB, and all of them together 128 MB. Remember that this also means every player can look at those files.
- The ender dragon can't have a custom model.

## 11. Sharing the mod

`gradlew.bat build` makes `build/libs/mobwright-neoforge-1.21.1-<version>.jar`. The version is in `gradle.properties`. That one file is
all players need: [GeckoLib](https://github.com/bernie-g/geckolib) (MIT license), which shows the Blockbench models, is inside.

To release a new version on GitHub: change `mod_version` in `gradle.properties`, write what's new in `RELEASE-NOTES.md`,
commit and push. GitHub then builds the jar and puts it under **Releases**.

To install it: get Minecraft 1.21.1 with [NeoForge](https://neoforged.net) 21.1.150 or newer, and put the file in the
`mods` folder. To play together, the server and all players need it.

The example bandits, frost archers and brood mothers appear in the world by themselves. To stop that, empty
`config/mobwright/natural-spawns/examples.yml` (but keep the file) and type `/mobwright reload`.

There's no open license: all rights reserved.

## 12. For when you look at the code

Start with `MobwrightMod.java`: the comment at the top says what each folder is for.
To add a new skill action, look at the top of `skill/Actions.java`. It's one line in a list plus one small method.

- `gradlew.bat test` runs the automated tests. They start a small Minecraft server in memory and try out mobs and NPCs in it.
- `gradlew.bat runVisualCheck` starts the real game, plays through the example mobs by itself and saves pictures in
  `run/visual-check/screenshots`. If the MagicSpellsNeo project is next to this one and has been built, it also tries
  some spells. Add `-Ponly=npcs` to check only the NPCs, `-Ponly=editor` for the wand and the mob editor, or
  `-Ponly=jobs` for only their jobs and the bigger skills, `-Ponly=items`, `-Ponly=work` or `-Ponly=models`.
