# Mobwright 0.1.0-beta.1

The first beta, for Minecraft 1.21.1 with NeoForge. Build your own mobs and NPCs, in the game or in simple text files.

**Install:** put `mobwright-neoforge-1.21.1-0.1.0-beta.1.jar` in your `mods` folder. You need NeoForge 21.1.150 or newer.
GeckoLib is inside the file, so there's nothing else to download. To play together, the server and all players need it.

**Start:** make a world with cheats on, type `/mobwright wand`, and right-click with it.

- Custom mobs: stats, gear, models, behaviour, drops and boss bars, all from an in-game editor
- Skills, boss phases, projectiles and minions, written in text files
- Use any mob as a base, also from other mods
- NPCs with skins, dialogs and jobs: traders, guards, followers and workers
- Blockbench models, custom items, factions and spawners
- Mobs can cast spells if you also have MagicSpells Neo

**Good to know**
- This is a beta: make a backup of worlds you care about.
- It hasn't been tested on a separate server yet.
- Skills can't be edited in the game yet.
- A few example mobs appear in the world by themselves. To stop that, empty `config/mobwright/natural-spawns/examples.yml`
  (but keep the file) and type `/mobwright reload`.

Includes [GeckoLib](https://github.com/bernie-g/geckolib) (MIT) and [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
