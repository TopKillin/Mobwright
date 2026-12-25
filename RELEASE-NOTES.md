Build your own mobs, items and NPCs for Minecraft 1.21.1, in the game or in simple text files. No Java needed.

**Install:** put the jar below in the `mods` folder of a NeoForge 1.21.1 install (21.1.150 or newer). GeckoLib is inside, so there's nothing else to download. On a server, the server and every player need this version. This is a beta, so back up your worlds.

**Start:** make a world with cheats on, type `/mobwright wand`, and right-click with it.

- Custom mobs: stats, gear, levels, packs, stealth, their own behaviour, drops and boss bars
- Skills, boss phases, projectiles and minions
- NPCs with skins, dialogs and jobs: traders, guards, followers and workers
- Blockbench models, custom items, factions and spawners

**New in this version:**

- Projectiles in skills can look like a Blockbench model, an item or a block, and can spin and glow
- New `show-model` action: put a model or item somewhere for a while, like ice spikes or a crystal above a boss
- Two example effects to try: `ember_orb` and `ice_spikes`
- For other mods: they can put these models on their own projectiles, and steer NPCs

**Optional mods:** [Worldwright](https://github.com/TopKillin/Worldwright) uses these mobs and NPCs in factions that claim land and send raids. With MagicSpells 0.1.0-beta.5 or newer, mobs can cast its spells, and Spell Forge projectiles can carry your models.

**Good to know:** a few example mobs appear in the world by themselves. To stop that, empty `config/mobwright/natural-spawns/examples.yml` (but keep the file) and type `/mobwright reload`.

Includes [GeckoLib](https://github.com/bernie-g/geckolib) (MIT) and [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
