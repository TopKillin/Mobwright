Build your own mobs and NPCs for Minecraft 1.21.1, in the game or in simple text files. No Java needed.

**Install:** put the jar below in the `mods` folder of a NeoForge 1.21.1 install (21.1.150 or newer). GeckoLib is inside, so there's nothing else to download. On a server, the server and every player need this version. This is a beta, so back up your worlds.

**Start:** make a world with cheats on, type `/mobwright wand`, and right-click with it.

- Custom mobs: stats, gear, levels, packs, stealth, their own behaviour, drops and boss bars
- Skills, boss phases, projectiles and minions
- NPCs with skins, dialogs and jobs: traders, guards, followers and workers
- Blockbench models, factions and spawners

**Fixed in this version:** choosing a class or job in the NPC editor crashed the game, if that answer, trade or role was for everyone until then. If you have 0.1.0-beta.9, please update.

**Classes and jobs** (with Spellwright 0.1.0-beta.10 or newer)

- NPCs look at who you are: answers, trades, a whole shop or hiring someone can be for some classes, job levels or magic levels only, with `needs: { class: fire_mage }`
- Choose it in the NPC editor: the **all** button next to an answer or trade, or on the Role tab
- Skills and drops can look at it too, with the new conditions `class`, `job-level` and `magic-level`. So a boss can drop something else for every class
- Texts can show `%player:class%`, `%player:subclass%` and `%player:job-level:miner%`

**Codes in texts**

- Texts can show real values: `%player:health%`, `%caster:name%`, `%target:health:0%` and more. They work in what NPCs say, in chat messages, big texts and commands, in boss bars and in the message of a spawner
- With Spellwright 0.1.0-beta.9 or newer also `%player:mana%`, `%player:magic-level%`, the rank and cooldown of a spell, and your own variables
- The level of a mob, its faction, and a player's reputation with it: `%caster:level%`, `%caster:faction%`, `%player:reputation%`
- Mistakes in a code are shown when you reload

**Optional mods:** With [Itemwright](https://github.com/TopKillin/Itemwright), mobs can drop, wear and trade your own items. [Worldwright](https://github.com/TopKillin/Worldwright) uses these mobs and NPCs in factions that claim land and send raids. With Spellwright 0.1.0-beta.8 or newer, mobs and NPCs can cast its spells, and Spell Forge projectiles can carry your models.

**Good to know:** a few example mobs appear in the world by themselves. To stop that, empty `config/mobwright/natural-spawns/examples.yml` (but keep the file) and type `/mobwright reload`.

Includes [GeckoLib](https://github.com/bernie-g/geckolib) (MIT) and [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
