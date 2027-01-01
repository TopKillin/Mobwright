package com.example.mobwright.mob;

import com.example.mobwright.spawner.PlacedSpawners;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Places spawners in a running game. */
@ExtendWith(EphemeralTestServerProvider.class)
class SpawnerTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    private static final BlockPos POS = BlockPos.containing(SPOT);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> level.setChunkForced(0, 0, true));
        game.load("boss:\n  base: cow\n  despawn: false\n");
        game.ticks(5);
    }

    @AfterEach
    void cleanUp() {
        game.cleanUp();
    }

    private void place(String id) {
        game.run(level -> assertTrue(PlacedSpawners.of(level).place(id, POS)));
    }

    private static List<Cow> cows(ServerLevel level) {
        return level.getEntitiesOfClass(Cow.class, AABB.ofSize(SPOT, 40, 40, 40));
    }

    private int count() { return game.call(level -> cows(level).size()); }

    @Test
    void sleepsUntilAPlayerComesClose() throws Exception {
        game.loadSpawners("lair:\n  mob: boss\n  players-within: 5\n");
        place("lair");
        game.ticks(20);
        assertEquals(0, count());
        game.addPlayer(SPOT.add(3, 0, 0));
        game.ticks(20);
        assertEquals(1, count());
        assertEquals("boss", game.call(level -> Mobs.definitionOf(cows(level).getFirst()).id()));
    }

    @Test
    void bossComesBackAFullWaitAfterItDied() throws Exception {
        game.loadSpawners("lair:\n  mob: boss\n  every: 5\n");
        game.addPlayer(SPOT);
        place("lair");
        // Much longer than the wait: the time it was alive must not count.
        game.ticks(250);
        assertEquals(1, count());
        long killedAt = game.call(level -> {
            cows(level).forEach(Mob::discard);
            return level.getGameTime();
        });
        long[] backAt = new long[1];
        long deadline = System.currentTimeMillis() + 20_000;
        while (backAt[0] == 0 && System.currentTimeMillis() < deadline) {
            game.ticks(1);
            game.run(level -> {
                if (!cows(level).isEmpty()) backAt[0] = level.getGameTime() - cows(level).getFirst().tickCount;
            });
        }
        long waited = backAt[0] - killedAt;
        assertTrue(waited >= 90 && waited <= 115, "waited " + waited + " ticks instead of about 100");
    }

    @Test
    void respectsAmountAndMaxAlive() throws Exception {
        game.loadSpawners("herd:\n  mobs: { boss: 1, cow: 1 }\n  every: 3\n  amount: 2\n  max-alive: 5\n  radius: 5\n");
        game.addPlayer(SPOT);
        place("herd");
        game.ticks(8);
        // Only the oldest ones: the test server is so fast that the next group may be here already.
        game.run(level -> {
            int oldest = cows(level).stream().mapToInt(cow -> cow.tickCount).max().orElse(-1);
            assertEquals(2, cows(level).stream().filter(cow -> cow.tickCount == oldest).count());
        });
        game.run(level -> cows(level).forEach(cow -> {
            assertTrue(cow.position().distanceTo(SPOT) < 9, cow.position().toString());
            assertEquals(-60, cow.getY(), 0.6);
        }));
        game.ticks(200);
        assertEquals(5, count(), "2 at a time, but never more than 5");
    }

    @Test
    void onlySpawnsAtTheRightTime() throws Exception {
        game.loadSpawners("owls:\n  mob: boss\n  time: night\n");
        game.addPlayer(SPOT);
        game.run(level -> level.setDayTime(6000));
        game.ticks(5);
        place("owls");
        game.ticks(20);
        assertEquals(0, count());
        game.run(level -> level.setDayTime(18000));
        game.ticks(20);
        assertEquals(1, count());
    }

    @Test
    void savingKeepsTrackOfLivingMobs() throws Exception {
        game.loadSpawners("lair:\n  mob: boss\n");
        game.addPlayer(SPOT);
        place("lair");
        game.ticks(20);
        game.run(level -> {
            CompoundTag saved = PlacedSpawners.of(level).save(new CompoundTag(), level.registryAccess());
            PlacedSpawners loaded = PlacedSpawners.read(saved, level.registryAccess());
            assertEquals(1, loaded.spots().size());
            assertEquals("lair", loaded.spots().getFirst().id);
            assertEquals(POS, loaded.spots().getFirst().pos);
            assertEquals(1, loaded.spots().getFirst().aliveCount());
            assertEquals(saved, loaded.save(new CompoundTag(), level.registryAccess()));
        });
    }

    /** For example when someone deleted the mob with a world editor. */
    @Test
    void doesntWaitForeverForAMobThatNoLongerExists() throws Exception {
        game.loadSpawners("lair:\n  mob: boss\n  every: 0.5\n");
        game.addPlayer(SPOT);
        game.run(level -> {
            CompoundTag ghost = new CompoundTag();
            ghost.putUUID("uuid", UUID.randomUUID());
            ghost.putLong("lastSeen", POS.asLong());
            ListTag alive = new ListTag();
            alive.add(ghost);
            CompoundTag spot = new CompoundTag();
            spot.putString("id", "lair");
            spot.putLong("pos", POS.asLong());
            spot.put("alive", alive);
            ListTag spots = new ListTag();
            spots.add(spot);
            CompoundTag saved = new CompoundTag();
            saved.put("spawners", spots);
            PlacedSpawners.of(level).spots().addAll(PlacedSpawners.read(saved, level.registryAccess()).spots());
        });
        game.ticks(30);
        assertEquals(1, count());
    }

    @Test
    void removesTheNearestOne() throws Exception {
        game.run(level -> {
            PlacedSpawners placed = PlacedSpawners.of(level);
            assertTrue(placed.place("a", POS));
            assertFalse(placed.place("b", POS), "one spawner per spot");
            assertTrue(placed.place("b", POS.east(5)));
            assertNull(placed.removeNearest(POS.above(50), 16));
            assertEquals("b", placed.removeNearest(POS.east(4), 16).id);
            assertEquals(1, placed.spots().size());
        });
    }
}
