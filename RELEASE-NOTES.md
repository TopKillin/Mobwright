Build your own mobs and NPCs for Minecraft 1.21.1, in the game or in simple text files. No Java needed.

**Install:** put the jar below in the `mods` folder of a NeoForge 1.21.1 install (21.1.150 or newer). GeckoLib is inside, so there's nothing else to download. On a server, the server and every player need this version. This is a beta, so back up your worlds.

**Start:** make a world with cheats on, type `/mobwright wand`, and right-click with it.

- Custom mobs: stats, gear, levels, packs, stealth, their own behaviour, drops and boss bars
- Skills, boss phases, projectiles and minions
- NPCs with skins, dialogs and jobs: traders, guards, followers and workers
- Blockbench models, factions and spawners

**New in this version:**

- **NPCs can have skills**, just like mobs: cast spells, shoot, heal, summon and more. There's a new Skills tab in the NPC editor
- **Add spell**: choose any Spellwright spell for a mob or NPC, also your own from the Spell Forge, and then when it's cast
- NPCs can stay at a distance while they fight, with `keep-distance`. The editor sets it when you give a spell to an NPC with empty hands
- With Spellwright 0.1.0-beta.8 (the new name of MagicSpells), the same forged spell works for players and for mobs. You don't have to change *Affects* any more
- For Itemwright items: `when: hook`, for fishing rods

**Optional mods:** With [Itemwright](https://github.com/TopKillin/Itemwright), mobs can drop, wear and trade your own items. [Worldwright](https://github.com/TopKillin/Worldwright) uses these mobs and NPCs in factions that claim land and send raids. With Spellwright 0.1.0-beta.8 or newer, mobs and NPCs can cast its spells, and Spell Forge projectiles can carry your models.

**Good to know:** a few example mobs appear in the world by themselves. To stop that, empty `config/mobwright/natural-spawns/examples.yml` (but keep the file) and type `/mobwright reload`.

Includes [GeckoLib](https://github.com/bernie-g/geckolib) (MIT) and [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
