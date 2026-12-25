package com.example.mobwright.mob;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.patrol.Patrol;
import com.example.mobwright.patrol.Route;
import com.example.mobwright.patrol.Routes;
import com.example.mobwright.stealth.Awareness;
import com.example.mobwright.stealth.Stealth;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** Mobs that walk a route. */
@ExtendWith(EphemeralTestServerProvider.class)
class PatrolTest {
    private static final BlockPos A = new BlockPos(4, -60, 4);
    private static final BlockPos B = new BlockPos(11, -60, 4);
    private static final BlockPos C = new BlockPos(11, -60, 11);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) level.setChunkForced(x, z, true);
            }
        });
        assertEquals(List.of(), game.load("""
                guard:
                  base: zombie
                  fire-proof: true
                  despawn: false
                  senses: { search: 1 }
                own_goals:
                  base: zombie
                  fire-proof: true
                  despawn: false
                  goals: [ melee, stroll, look-around ]
                """).problems());
    }

    @AfterEach
    void cleanUp() {
        game.run(level -> List.copyOf(Routes.of(level).all().keySet()).forEach(Routes.of(level)::remove));
        game.cleanUp();
    }

    private static Route route(boolean loop, BlockPos... points) {
        return new Route(java.util.Arrays.stream(points).map(pos -> new Route.Point(pos, 90)).toList(), 5, loop);
    }

    private Mob patrolling(String id, BlockPos at, String route) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, Vec3.atBottomCenterOf(at), 0);
            assertTrue(Patrol.assign(mob, route));
            return mob;
        });
    }

    private boolean waitFor(int ticks, Predicate<ServerLevel> done) {
        for (int i = 0; i < ticks; i++) {
            if (game.<Boolean>call(done::test)) return true;
            game.ticks(1);
        }
        return false;
    }

    private void reaches(Mob mob, BlockPos pos) {
        assertTrue(waitFor(600, level -> pos.distToCenterSqr(mob.position().add(0, 0.5, 0)) < 2.5), "reaches " + pos.toShortString());
    }

    @Test
    void walksThereAndBack() {
        game.run(level -> Routes.of(level).set("hall", route(false, A, B, C)));
        for (String id : List.of("guard", "own_goals", "zombie")) {
            Mob mob = patrolling(id, A, "hall");
            for (BlockPos pos : List.of(A, B, C, B, A)) reaches(mob, pos);
            game.run(level -> mob.discard());
        }
    }

    @Test
    void knowsWhichPointComesNext() {
        assertEquals(List.of(1, 2, 1, 0, 1), order(route(false, A, B, C)));
        assertEquals(List.of(1, 2, 0, 1, 2), order(route(true, A, B, C)));
        assertEquals(List.of(0, 0, 0, 0, 0), order(route(false, A)));
    }

    private static List<Integer> order(Route route) {
        Patrol patrol = new Patrol("test");
        return java.util.stream.IntStream.range(0, 5).mapToObj(i -> {
            patrol.advance(route);
            return patrol.next();
        }).toList();
    }

    @Test
    void aGuardGoesBackToItsPostAfterANoise() {
        game.run(level -> Routes.of(level).set("post", route(false, A)));
        Mob guard = patrolling("guard", A, "post");
        assertTrue(waitFor(200, level -> Math.abs(Mth.wrapDegrees(guard.getYHeadRot() - 90)) < 10), "looks the way the point says");
        Vec3 noise = Vec3.atBottomCenterOf(A.offset(0, 0, 6));
        game.run(level -> Stealth.noise(level, noise, 1, null));
        assertTrue(waitFor(400, level -> guard.position().distanceTo(noise) <= 2.5), "goes to look");
        reaches(guard, A);
        assertEquals(Awareness.State.CALM, game.call(level -> Stealth.awarenessOf(guard).state()));
        assertTrue(waitFor(200, level -> Math.abs(Mth.wrapDegrees(guard.getYHeadRot() - 90)) < 10), "and looks that way again");
    }

    @Test
    void isSavedWithTheMobAndTheWorld() {
        game.run(level -> {
            Route route = route(true, A, B).withWait(33);
            Routes.of(level).set("hall", route);
            CompoundTag tag = Routes.of(level).save(new CompoundTag(), level.registryAccess());
            assertEquals(route, Routes.read(tag, level.registryAccess()).get("hall"));

            Mob mob = Mobs.spawnAny(level, "guard", Vec3.atBottomCenterOf(B), 0);
            Patrol.assign(mob, "hall");
            Patrol patrol = mob.getData(ModAttachments.PATROL);
            assertEquals(1, patrol.next(), "starts at the closest point");
            Patrol copy = Patrol.CODEC.parse(NbtOps.INSTANCE, Patrol.CODEC.encodeStart(NbtOps.INSTANCE, patrol).getOrThrow()).getOrThrow();
            assertEquals("hall", copy.route());
            assertEquals(1, copy.next());

            assertTrue(Patrol.stop(mob));
            assertFalse(Patrol.stop(mob));
        });
    }

    @Test
    void someMobsCantPatrol() {
        game.run(level -> {
            for (String id : List.of("slime", "villager", "piglin")) {
                Mob mob = Mobs.spawnAny(level, id, Vec3.atBottomCenterOf(B), 0);
                assertFalse(Patrol.assign(mob, "hall"), id);
            }
            for (String id : List.of("zombie", "skeleton", "vindicator")) {
                Mob mob = Mobs.spawnAny(level, id, Vec3.atBottomCenterOf(B), 0);
                assertNull(Patrol.whyNot(mob), id);
            }
        });
    }

    @Test
    void theCommandsWork() {
        game.run(level -> {
            var source = level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
            var commands = level.getServer().getCommands();
            commands.performPrefixedCommand(source.withPosition(Vec3.atBottomCenterOf(A)), "mobwright patrol add gate");
            commands.performPrefixedCommand(source.withPosition(Vec3.atBottomCenterOf(B)), "mobwright patrol add gate");
            commands.performPrefixedCommand(source, "mobwright patrol wait gate 1.5");
            commands.performPrefixedCommand(source, "mobwright patrol loop gate true");
            Route route = Routes.of(level).get("gate");
            assertEquals(List.of(A, B), route.points().stream().map(Route.Point::pos).toList());
            assertEquals(30, route.pause());
            assertTrue(route.loop());

            Mob mob = Mobs.spawnAny(level, "guard", Vec3.atBottomCenterOf(A), 0);
            commands.performPrefixedCommand(source.withPosition(mob.position()), "mobwright patrol assign gate");
            assertTrue(mob.hasData(ModAttachments.PATROL));
            commands.performPrefixedCommand(source.withPosition(mob.position()), "mobwright patrol stop");
            assertFalse(mob.hasData(ModAttachments.PATROL));
            commands.performPrefixedCommand(source, "mobwright patrol remove gate");
            assertNull(Routes.of(level).get("gate"));
        });
    }
}
