package com.example.mobwright.mob;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.spawner.PlacedSpawners;
import com.example.mobwright.spawning.SpawnRule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Levels, scaling, packs, and the new spawn options, in a running game. */
@ExtendWith(EphemeralTestServerProvider.class)
class SpawnAndLevelTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    private static final BlockPos POS = BlockPos.containing(SPOT);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.run(level -> {
            level.setChunkForced(0, 0, true);
            level.setChunkForced(1, 0, true);
            level.setChunkForced(2, 0, true);
        });
    }

    @AfterEach
    void cleanUp() {
        game.cleanUp();
    }

    private Mob spawn(String id, Vec3 at) {
        return game.call(level -> Mobs.spawnAny(level, id, at, 0));
    }

    private static List<Cow> cows(ServerLevel level) {
        return level.getEntitiesOfClass(Cow.class, AABB.ofSize(SPOT, 80, 40, 80));
    }

    /** Only this test's own mobs, in case another test left a cow behind. */
    private static List<Cow> imps(ServerLevel level) {
        return cows(level).stream().filter(cow -> Mobs.is(cow, "imp")).toList();
    }

    @Test
    void levelsAddToStatsAndName() throws Exception {
        assertEquals(List.of(), game.load("""
                brute:
                  base: cow
                  name: "[{level}] Brute"
                  health: 20
                  level: 3
                  per-level: { health: 10, speed: 50%, xp: 100% }
                plain:
                  base: cow
                  health: 20
                """).problems());
        Mob brute = spawn("brute", SPOT);
        game.run(level -> {
            assertEquals(3, Mobs.dataOf(brute).level());
            assertEquals(40, brute.getMaxHealth(), 0.01, "20 and 10 for each of 2 levels");
            assertEquals(40, brute.getHealth(), 0.01);
            assertEquals(0.2 * 2, brute.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED), 0.001,
                    "a cow's speed, and half of it twice");
            assertEquals("[3] Brute", brute.getCustomName().getString());
            assertEquals(30, Mobs.definitionOf(brute).levels().xp(10, 3));
        });
        Mob plain = spawn("plain", SPOT);
        game.run(level -> {
            assertEquals(1, Mobs.dataOf(plain).level());
            assertEquals(20, plain.getMaxHealth(), 0.01);
        });
    }

    @Test
    void theWorldRaisesTheLevel() throws Exception {
        game.load("""
                far:
                  base: cow
                  level-from: { distance: 100, difficulty: 2 }
                  max-level: 4
                """);
        BlockPos home = game.call(ServerLevel::getSharedSpawnPos);
        game.run(level -> level.getServer().setDifficulty(Difficulty.NORMAL, true));
        Mob near = spawn("far", Vec3.atBottomCenterOf(home));
        Mob away = spawn("far", Vec3.atBottomCenterOf(home).add(250, 0, 0));
        game.run(level -> {
            assertEquals(3, Mobs.dataOf(near).level(), "1, and 2 for Normal");
            assertEquals(4, Mobs.dataOf(away).level(), "1 + 2 + 2 is 5, but max-level is 4");
        });
    }

    @Test
    void bossesGetStrongerForEachPlayer() throws Exception {
        game.load("boss:\n  base: cow\n  health: 20\n  per-player: { health: 50%, range: 16 }\n");
        game.addPlayer(SPOT.add(2, 0, 0));
        game.addPlayer(SPOT.add(-2, 0, 0));
        game.addPlayer(SPOT.add(0, 0, 2));
        game.addPlayer(SPOT.add(100, 0, 0)); // too far
        Mob boss = spawn("boss", SPOT);
        game.run(level -> {
            assertEquals(2, Mobs.dataOf(boss).extraPlayers());
            assertEquals(40, boss.getMaxHealth(), 0.01);
        });
    }

    @Test
    void moreDropsForHigherLevels() throws Exception {
        game.load("""
                rich:
                  base: cow
                  level: 3
                  per-level: { drops: 100% }
                  drops: [ { item: emerald, amount: 2 } ]
                """);
        Mob rich = spawn("rich", SPOT);
        int dropped = game.call(level -> {
            rich.kill();
            return level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(SPOT, 10, 10, 10)).stream()
                    .mapToInt(item -> item.getItem().getCount()).sum();
        });
        assertEquals(6, dropped, "2, doubled for each of 2 levels: 2 + 2 + 2");
    }

    @Test
    void mountsAndFollowersComeAlong() throws Exception {
        assertEquals(List.of(), game.load("""
                chief:
                  base: cow
                  despawn: false
                  rides: pig
                  followers: { mob: chicken, amount: 2 }
                """).problems());
        Mob chief = spawn("chief", SPOT);
        game.ticks(2);
        game.run(level -> {
            assertInstanceOf(Pig.class, chief.getVehicle());
            assertTrue(((Mob) chief.getVehicle()).isPersistenceRequired());
            List<Chicken> pack = level.getEntitiesOfClass(Chicken.class, AABB.ofSize(SPOT, 20, 20, 20));
            assertEquals(2, pack.size());
            for (Chicken follower : pack) {
                assertEquals(chief, Minions.masterOf(follower));
                assertTrue(follower.hasData(ModAttachments.PACK));
                follower.teleportTo(SPOT.x + 15, SPOT.y, SPOT.z);
            }
        });
        game.ticks(100);
        game.run(level -> {
            for (Chicken follower : level.getEntitiesOfClass(Chicken.class, AABB.ofSize(SPOT, 60, 20, 60))) {
                assertTrue(follower.distanceTo(chief) < 14, "it walks back to its leader: " + follower.distanceTo(chief));
            }
        });
    }

    @Test
    void aMobThatFollowsItselfStops() throws Exception {
        game.load("loop:\n  base: cow\n  followers: { mob: loop, amount: 1 }\n");
        spawn("loop", SPOT);
        assertEquals(4, (int) game.call(level -> cows(level).size()), "the leader and three levels of followers, then it stops");
    }

    @Test
    void spawnersSetTheLevelAndWarnFirst() throws Exception {
        game.load("imp:\n  base: cow\n  despawn: false\n  per-level: { health: 1 }\n");
        game.loadSpawners("""
                portal:
                  mob: imp
                  every: 1
                  level: 7
                  effects: { particles: portal, sound: entity.evoker.prepare_summon, message: "&5Something comes", warning: 30 }
                """);
        game.addPlayer(SPOT);
        game.run(level -> assertTrue(PlacedSpawners.of(level).place("portal", POS)));
        game.ticks(15);
        // A long warning, because on a busy computer the game can be many ticks further when this looks.
        assertEquals(0, (int) game.call(level -> imps(level).size()), "still the warning");
        game.ticks(640);
        game.run(level -> {
            assertEquals(1, imps(level).size());
            assertEquals(7, Mobs.dataOf(imps(level).getFirst()).level());
        });
    }

    @Test
    void theLeashBringsThemBack() throws Exception {
        game.load("guard:\n  base: cow\n  despawn: false\n");
        game.loadSpawners("post:\n  mob: guard\n  leash: 6\n  radius: 2\n");
        game.addPlayer(SPOT);
        game.run(level -> assertTrue(PlacedSpawners.of(level).place("post", POS)));
        game.ticks(30);
        game.run(level -> cows(level).getFirst().teleportTo(SPOT.x + 30, SPOT.y, SPOT.z));
        game.ticks(20);
        game.run(level -> assertTrue(cows(level).getFirst().position().distanceTo(SPOT) < 6,
                "much too far, so it's put back: " + cows(level).getFirst().position()));
    }

    @Test
    void spawnersCheckConditions() throws Exception {
        game.load("imp:\n  base: cow\n");
        game.loadSpawners("hard:\n  mob: imp\n  every: 1\n  difficulty: hard\n");
        game.addPlayer(SPOT);
        game.run(level -> {
            level.getServer().setDifficulty(Difficulty.NORMAL, true);
            assertTrue(PlacedSpawners.of(level).place("hard", POS));
        });
        game.ticks(30);
        assertEquals(0, (int) game.call(level -> cows(level).size()));
        game.run(level -> level.getServer().setDifficulty(Difficulty.HARD, true));
        game.ticks(30);
        assertEquals(1, (int) game.call(level -> cows(level).size()));
    }

    @Test
    void newConditionsSayWhy() throws Exception {
        game.load("imp:\n  base: cow\n");
        Files.createDirectories(folder.resolve("natural-spawns"));
        Files.writeString(folder.resolve("natural-spawns/test.yml"), """
                full: { mob: imp, moon: full }
                later: { mob: imp, min-days: 3 }
                hard: { mob: imp, difficulty: [hard] }
                village: { mob: imp, structures: "#village" }
                few: { mob: imp, max-in-world: 1 }
                """);
        assertEquals(List.of(), game.call(level -> Mobs.reload(level.getServer(), folder)).problems());
        game.run(level -> {
            level.setDayTime(18000 + 24000); // day 1: not a full moon
            level.getServer().setDifficulty(Difficulty.NORMAL, true);
            SpawnRule full = Mobs.spawnRules().get("full");
            assertTrue(full.whyNot(level, POS, "imp").startsWith("wrong moon"), full.whyNot(level, POS, "imp"));
            assertTrue(Mobs.spawnRules().get("later").whyNot(level, POS, "imp").startsWith("too early"));
            assertTrue(Mobs.spawnRules().get("hard").whyNot(level, POS, "imp").startsWith("wrong difficulty"));
            assertEquals("not inside a fitting structure", Mobs.spawnRules().get("village").whyNot(level, POS, "imp"));
            assertNull(Mobs.spawnRules().get("few").whyNot(level, POS, "imp"));
            Mobs.spawnAny(level, "imp", SPOT, 0);
            assertTrue(Mobs.spawnRules().get("few").whyNot(level, POS, "imp").startsWith("there are already 1"));
            level.setDayTime(18000 + 24000 * 8); // a full moon again, and day 8
            assertNull(full.whyNot(level, POS, "imp"));
            assertNull(Mobs.spawnRules().get("later").whyNot(level, POS, "imp"));
            level.setDayTime(18000);
        });
    }

    @Test
    void skillsKnowTheLevel() throws Exception {
        assertEquals(List.of(), game.load("""
                hero:
                  base: cow
                  level: 4
                  skills:
                    - when: hurt
                      if: { level-above: 3 }
                      target: self
                      do: [ { effect: { id: glowing, seconds: 10 } } ]
                    - when: hurt
                      if: { level-below: 4 }
                      target: self
                      do: [ { effect: { id: slowness, seconds: 10 } } ]
                """).problems());
        Mob hero = spawn("hero", SPOT);
        game.ticks(3);
        game.run(level -> hero.hurt(level.damageSources().generic(), 1));
        game.ticks(2);
        game.run(level -> {
            assertTrue(hero.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING));
            assertFalse(hero.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN));
        });
    }

    @Test
    void wrongOptionsAreExplained() throws Exception {
        assertTrue(problem(game.load("a:\n  base: cow\n  level: 5\n  max-level: 3\n")).contains("above max-level"));
        assertTrue(problem(game.load("a:\n  base: cow\n  per-level: { drops: 2 }\n")).contains("percentage"));
        assertTrue(problem(game.load("a:\n  base: cow\n  rides: pigg\n")).contains("pig"));
        game.load("a:\n  base: cow\n");
        assertTrue(problem(game.loadSpawners("s:\n  mob: a\n  moon: blue\n")).contains("the moon can be"));
        assertTrue(problem(game.loadSpawners("s:\n  mob: a\n  leash: 1\n  radius: 3\n")).contains("shorter than the radius"));
    }

    private static String problem(MobLoader.Result result) {
        return String.join("\n", result.problems().stream().map(Object::toString).toList());
    }
}
