package com.example.mobwright.mob;

import com.example.mobwright.config.GameLookup;
import net.minecraft.resources.ResourceLocation;
import com.example.mobwright.config.Problems;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Reading mob files, and above all: saying clearly what's wrong with them. */
@ExtendWith(EphemeralTestServerProvider.class)
class MobLoaderTest {
    @TempDir
    Path folder;
    HolderLookup.Provider registries;

    @BeforeEach
    void setUp(MinecraftServer server) {
        registries = server.registryAccess();
    }

    private MobLoader.Result load(String yaml) throws Exception {
        return load(yaml, MobLoader.Result.EMPTY);
    }

    private MobLoader.Result load(String yaml, MobLoader.Result previous) throws Exception {
        return loadFile("mobs/test.yml", yaml, previous);
    }

    private MobLoader.Result loadFile(String file, String yaml, MobLoader.Result previous) throws Exception {
        Files.createDirectories(folder.resolve(file).getParent());
        Files.writeString(folder.resolve(file), yaml);
        return MobLoader.load(folder, registries, previous);
    }

    /** Loads a broken file and checks that exactly one problem is reported, with this line and text. */
    private void assertProblem(String yaml, int line, String... words) throws Exception {
        List<Problems.Problem> problems = load(yaml).problems();
        assertEquals(1, problems.size(), () -> "expected one problem but got " + problems);
        String text = problems.get(0).toString();
        assertEquals(line, problems.get(0).line(), text);
        for (String word : words) assertTrue(text.contains(word), () -> "'" + word + "' isn't in: " + text);
    }

    @Test
    void shippedExamplesHaveNoProblems() throws Exception {
        for (String file : List.of("mobs/examples.yml", "drops/examples.yml", "natural-spawns/examples.yml", "spawners/examples.yml", "skills/examples.yml", "factions/examples.yml", "npcs/old_tom.yml", "npcs/village.yml", "npcs/workers.yml", "buildings/cottage.nbt", "skins/old_tom.png", "models/ember_brute.geo.json", "models/ember_brute.animation.json", "models/ember_brute.png",
                "effects/ember_orb.geo.json", "effects/ember_orb.animation.json", "effects/ember_orb.png", "effects/ice_spikes.geo.json", "effects/ice_spikes.animation.json", "effects/ice_spikes.png")) {
            Path target = folder.resolve(file.replace("effects/", "models/effects/"));
            Files.createDirectories(target.getParent());
            try (InputStream in = MobLoader.class.getResourceAsStream("/examples/" + file)) {
                assertNotNull(in, file);
                Files.copy(in, target);
            }
        }
        MobLoader.Result result = MobLoader.load(folder, registries, MobLoader.Result.EMPTY);
        assertEquals(List.of(), result.problems());
        assertEquals(Set.of("ember_brute", "frost_archer", "brood_mother", "broodling", "bandit", "bandit_chief", "grumpy_cow", "helper_wolf"), result.mobs().keySet());

        assertEquals(Set.of("brute_lair", "spider_nest"), result.spawners().keySet());
        assertEquals(Set.of("start", "about", "advice"), result.npcs().get("old_tom").dialog().pages().keySet());

        MobDefinition brute = result.mobs().get("ember_brute");
        assertEquals(EntityType.ZOMBIE, brute.base());
        assertEquals("Ember Brute", brute.name().getString());
        assertEquals(5, brute.skills().size());
        assertFalse(brute.keepNormalDrops());
        assertEquals(1, brute.drops().drops().get(0).amount().min());
        assertEquals(3, brute.drops().drops().get(0).amount().max());
        assertEquals(0.5, brute.drops().drops().get(0).chance());
        assertTrue(result.mobs().get("frost_archer").equipment().get(EquipmentSlot.MAINHAND).is(Items.BOW));
    }

    /** People will copy this one, so it had better work. Tests run in build/minecraft-junit. */
    @Test
    void readmeExampleHasNoProblems() throws Exception {
        String readme = Files.readString(Path.of("../../README.md")).replace("\r", "");
        int start = readme.indexOf("```yaml\ngoblin:") + "```yaml\n".length();
        MobLoader.Result result = load(readme.substring(start, readme.indexOf("```", start)));
        assertEquals(List.of(), result.problems());
        assertTrue(result.mobs().containsKey("goblin"));

        int spawner = readme.indexOf("```yaml\ngoblin_camp:") + "```yaml\n".length();
        MobLoader.Result camp = loadFile("spawners/test.yml", readme.substring(spawner, readme.indexOf("```", spawner)), result);
        assertEquals(List.of(), camp.problems());
        assertTrue(camp.spawners().containsKey("goblin_camp"));

        int npc = readme.indexOf("```yaml\nguard:") + "```yaml\n".length();
        MobLoader.Result guard = loadFile("npcs/test.yml", readme.substring(npc, readme.indexOf("```", npc)), camp);
        assertTrue(guard.npcs().containsKey("guard"), guard.problems()::toString);
        assertEquals(1, guard.problems().size(), "only the missing skin: " + guard.problems());

        // All of them together, because they use each other. The others are tested in pieces above.
        String mobs = "";
        for (String[] block : new String[][]{{"ice_nova", "skills"}, {"town", "factions"}, {"baker", "npcs"}, {"frost_king", "mobs"}, {"wolf_rider", "mobs"}}) {
            int from = readme.indexOf("```yaml\n" + block[0] + ":") + "```yaml\n".length();
            String text = readme.substring(from, readme.indexOf("```", from));
            if (block[1].equals("mobs")) text = mobs += text;
            Files.createDirectories(folder.resolve(block[1]));
            Files.writeString(folder.resolve(block[1] + "/test.yml"), text);
        }
        Files.delete(folder.resolve("spawners/test.yml")); // its goblin is gone
        MobLoader.Result all = MobLoader.load(folder, registries, MobLoader.Result.EMPTY);
        assertEquals(List.of(), all.problems());

        Files.writeString(folder.resolve("mobs/goblin.yml"), readme.substring(start, readme.indexOf("```", start)));
        for (String[] block : new String[][]{{"goblin_pack", "natural-spawns"}, {"goblins_for_zombies", "natural-spawns"}, {"goblin_loot", "drops"}}) {
            int from = readme.indexOf("```yaml\n" + block[0] + ":") + "```yaml\n".length();
            Files.createDirectories(folder.resolve(block[1]));
            Files.writeString(folder.resolve(block[1] + "/" + block[0] + ".yml"), readme.substring(from, readme.indexOf("```", from)));
        }
        MobLoader.Result items = MobLoader.load(folder, registries, MobLoader.Result.EMPTY);
        assertEquals(List.of(), items.problems());
        assertEquals(2, items.spawnRules().size());
        Files.delete(folder.resolve("mobs/goblin.yml"));
        assertEquals(Set.of("frost_king", "wolf_rider"), all.mobs().keySet());
        assertEquals(Set.of("town", "bandits"), all.factions().keySet());

        int added = readme.indexOf("```yaml\nangry_captain:") + "```yaml\n".length();
        String captain = readme.substring(added, readme.indexOf("```", added)).replace("othermod:captain", "vindicator");
        MobLoader.Result captains = loadFile("mobs/test.yml", captain, MobLoader.Result.EMPTY);
        assertTrue(captains.mobs().containsKey("angry_captain"), captains.problems()::toString);
    }

    @Test
    void remembersTheModInFrontOfAnId() {
        List<ResourceLocation> ids = List.of(ResourceLocation.parse("minecraft:pig"), ResourceLocation.parse("othermod:captain"));
        assertEquals(" Did you mean 'othermod:captain'?", GameLookup.closest("captain", ids, Set.of()));
        assertEquals(" Did you mean 'othermod:captain'?", GameLookup.closest("othermod:capten", ids, Set.of()));
        assertEquals(" Did you mean 'goblin'?", GameLookup.closest("goblen", ids, Set.of("goblin")));
        assertEquals("", GameLookup.closest("something_else", ids, Set.of()));
    }

    @Test
    void explainsTypos() throws Exception {
        assertProblem("a:\n  base: zombie\n  helth: 20\n", 3, "mobs/test.yml line 3", "helth", "Did you mean 'health'?");
        assertProblem("a:\n  base: zombee\n", 2, "no mob called 'zombee'", "zombie");
        assertProblem("a:\n  base: zombie\n  equipment: { hand: iron_ax }\n", 3, "iron_axe");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hit\n      target: self\n      do:\n        - heal: 1\n", 4, "skills #1", "spawn, attack, hurt, death, kill, fight, calm, alert, interact, signal, timer");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hurt\n      target: self\n      do:\n        - heel: 1\n", 7, "do #1", "Did you mean 'heal'?");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hurt\n      target: self\n      do:\n        - effect: { id: posion }\n", 7, "Did you mean 'poison'?");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hurt\n      target: self\n      do:\n        - sound: entity.zombie.hrt\n", 7, "entity.zombie.hurt");
    }

    @Test
    void explainsWrongValues() throws Exception {
        assertProblem("a:\n  base: zombie\n  health: lots\n", 3, "'lots' isn't a number");
        assertProblem("a:\n  base: zombie\n  health: 0\n", 3, "between 1 and 1024");
        assertProblem("a:\n  base: zombie\n  glowing: maybe\n", 3, "true or false");
        assertProblem("a:\n  base: zombie\n  drops:\n    - { item: stick, chance: 30 }\n", 4, "30%");
        assertProblem("a:\n  base: zombie\n  drops:\n    - { item: stick, amount: 3-1 }\n", 4, "1-3");
        assertProblem("a:\n  health: 5\n", 2, "'base' is missing");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: timer\n      target: self\n      do:\n        - heal: 1\n", 4, "'every' is missing");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hurt\n      do:\n        - damage: 1\n", 6, "who should 'damage' affect?");
        assertProblem("a:\n  base: zombie\n  skills:\n    - when: hurt\n      target: self\n", 4, "does nothing");
    }

    @Test
    void explainsYamlMistakes() throws Exception {
        assertProblem("a:\n\tbase: zombie\n", 2, "tab");
        assertProblem("a:\n  base: zombie\n  name: &6Golden Guy\n", 3, "quotes");
        assertProblem("a:\n  base: zombie\n  health: 5\n  health: 6\n", 4, "written twice");
        assertProblem("a:\n  base: zombie\n  name: \"oops\n", 4, "isn't valid YAML");
        assertProblem("- base: zombie\n", 1, "starting with its id");
        assertProblem("Big Mob:\n  base: zombie\n", 2, "small letters");
    }

    @Test
    void warningsDontStopAMobFromLoading() throws Exception {
        MobLoader.Result cow = load("a:\n  base: cow\n  damage: 5\n");
        assertTrue(cow.mobs().containsKey("a"));
        assertTrue(cow.problems().get(0).toString().contains("doesn't attack"), cow.problems().toString());

        MobLoader.Result summon = load("a:\n  base: zombie\n  skills:\n    - when: spawn\n      do:\n        - summon: nobody\n");
        assertTrue(summon.mobs().containsKey("a"));
        assertTrue(summon.problems().get(0).toString().contains("no mob called 'nobody'"), summon.problems().toString());
    }

    @Test
    void pointsOutBlockbenchProjectsThatWerentExported() throws Exception {
        Files.createDirectories(folder.resolve("models"));
        Files.writeString(folder.resolve("models/Big Guy.bbmodel"), "{}");
        assertProblem("a:\n  base: zombie\n  model: big_guy\n", 3, "Export it first");
        Files.writeString(folder.resolve("models/Big Guy.geo.json"), "{}");
        assertProblem("a:\n  base: zombie\n  model: big_guy\n", 3, "Export them from Blockbench again");
        Files.writeString(folder.resolve("models/Big Guy.geo.json"), "{ \"minecraft:geometry\": [ { \"bones\": [ { \"name\": \"root\" } ] } ] }");
        assertProblem("a:\n  base: zombie\n  model: big_guy\n", 3, "no texture");
        Files.writeString(folder.resolve("models/Big Guy.png"), "");
        assertEquals(List.of(), load("a:\n  base: zombie\n  model: big_guy\n").problems());
    }

    @Test
    void oneBrokenMobDoesntStopTheOthersAndKeepsItsOldVersion() throws Exception {
        MobLoader.Result good = load("a:\n  base: zombie\nb:\n  base: cow\n");
        assertEquals(2, good.mobs().size());

        MobLoader.Result broken = load("a:\n  base: zombeee\nb:\n  base: pig\n", good);
        assertEquals(EntityType.ZOMBIE, broken.mobs().get("a").base());
        assertEquals(EntityType.PIG, broken.mobs().get("b").base());
        assertEquals(List.of("a"), broken.keptOld());

        MobLoader.Result unreadable = load("a:\n\tbase: zombie\n", good);
        assertEquals(2, unreadable.mobs().size());

        MobLoader.Result deleted = load("b:\n  base: cow\n", good);
        assertEquals(Set.of("b"), deleted.mobs().keySet());
    }

    @Test
    void sameIdInTwoFilesIsReported() throws Exception {
        Files.createDirectories(folder.resolve("mobs"));
        Files.writeString(folder.resolve("mobs/another.yml"), "a:\n  base: cow\n");
        MobLoader.Result result = load("a:\n  base: zombie\n");
        assertEquals(EntityType.COW, result.mobs().get("a").base());
        assertTrue(result.problems().get(0).toString().contains("already a mob called 'a' in mobs/another.yml"));
    }

    @Test
    void explainsBossBarMistakes() throws Exception {
        assertProblem("a:\n  base: zombie\n  boss-bar: { color: rad }\n", 3, "Did you mean 'red'?");
        assertProblem("a:\n  base: zombie\n  boss-bar: { title: \"%caster:helth%\" }\n", 3, "Did you mean 'health'?");
        assertProblem("a:\n  base: zombie\n  boss-bar: { title: \"%target:mana%\" }\n", 3, "needs the Spellwright mod");
        assertProblem("a:\n  base: zombie\n  boss-bar: { segments: 7 }\n", 3, "1, 6, 10, 12 or 20");
        assertProblem("a:\n  base: zombie\n  boss-bar: maybe\n", 3, "true or false");
        assertNull(load("a:\n  base: zombie\n  boss-bar: false\n").mobs().get("a").bossBar());
        assertNotNull(load("a:\n  base: zombie\n  boss-bar: true\n").mobs().get("a").bossBar());
    }

    @Test
    void explainsSpawnerMistakes() throws Exception {
        assertSpawnerProblem("s:\n  mob: zombi\n", 2, "spawners/test.yml line 2", "no mob called 'zombi'");
        assertSpawnerProblem("s:\n  every: 5\n", 2, "either 'mob: zombie' or");
        assertSpawnerProblem("s:\n  mobs: [ zombie, skeleton ]\n", 2, "{ zombie: 3, skeleton: 1 }");
        assertSpawnerProblem("s:\n  mob: zombie\n  max-alife: 3\n", 3, "Did you mean 'max-alive'?");
        assertSpawnerProblem("s:\n  mob: zombie\n  time: midnight\n", 3, "day or night");
    }

    private void assertSpawnerProblem(String yaml, int line, String... words) throws Exception {
        List<Problems.Problem> problems = loadFile("spawners/test.yml", yaml, MobLoader.Result.EMPTY).problems();
        assertEquals(1, problems.size(), problems::toString);
        assertEquals(line, problems.get(0).line(), problems::toString);
        for (String word : words) assertTrue(problems.get(0).toString().contains(word), problems::toString);
    }

    /** The tests run without Spellwright, like most players will. */
    @Test
    void castSpellOnlyWarnsWithoutMagicSpells() throws Exception {
        MobLoader.Result result = load("a:\n  base: zombie\n  skills:\n    - when: attack\n      target: target\n      do:\n        - cast-spell: fireball\n");
        assertTrue(result.mobs().containsKey("a"));
        assertEquals(1, result.problems().size());
        assertTrue(result.problems().get(0).toString().contains("without the Spellwright mod"));
    }
}
