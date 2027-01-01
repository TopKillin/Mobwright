package com.example.mobwright.mob;

import com.example.mobwright.stealth.Awareness;
import com.example.mobwright.stealth.Stealth;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Mobs with senses: seeing, hearing, spotting, sneak attacks, alarms and searching. */
@ExtendWith(EphemeralTestServerProvider.class)
class StealthTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> {
            level.setChunkForced(0, 0, true);
            level.setChunkForced(0, 1, true);
            level.setChunkForced(0, -1, true);
        });
        assertEquals(List.of(), game.load("""
                guard:
                  base: zombie
                  fire-proof: true
                  despawn: false
                  senses: { search: 1 }
                  skills:
                    - when: alert
                      target: self
                      do: [ { effect: { id: glowing, seconds: 30 } } ]
                    - when: hurt
                      if: { spotted: true }
                      target: self
                      do: [ { effect: { id: speed, seconds: 30 } } ]
                plain_zombie:
                  base: zombie
                  fire-proof: true
                  despawn: false
                """).problems());
    }

    @AfterEach
    void cleanUp() {
        game.cleanUp();
    }

    /** Facing south, towards +z, without moving or turning by itself. */
    private Mob still(String id, Vec3 at) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, at, 0);
            mob.setNoAi(true);
            mob.setYHeadRot(0);
            mob.setXRot(0);
            return mob;
        });
    }

    private Awareness.State state(Mob mob) { return game.call(level -> Stealth.awarenessOf(mob).state()); }

    private static void sneak(Player player) {
        player.setShiftKeyDown(true);
        player.setPose(Pose.CROUCHING);
    }

    @Test
    void seesWhatIsInFrontButNotBehind() {
        Mob guard = still("guard", SPOT);
        Player behind = game.addPlayer(SPOT.add(0, 0, -5));
        game.ticks(40);
        assertEquals(Awareness.State.CALM, state(guard));
        assertNull(game.call(level -> guard.getTarget()));

        // Kept every tick: on a busy computer the server is many ticks further by the time we ask.
        List<Awareness.State> states = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        java.util.function.Consumer<net.neoforged.neoforge.event.tick.EntityTickEvent.Post> watch = event -> {
            if (event.getEntity() == guard) states.add(Stealth.awarenessOf(guard).state());
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, watch);
        Player ahead = game.addPlayer(SPOT.add(0, 0, 5));
        game.ticks(46);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(watch);
        assertEquals(Awareness.State.ALERT, state(guard));
        int spotted = states.indexOf(Awareness.State.ALERT);
        assertTrue(java.util.Collections.frequency(states.subList(0, spotted), Awareness.State.SUSPICIOUS) >= 6, () -> "the meter fills first: " + states);
        assertEquals(ahead, game.call(level -> guard.getTarget()));
        assertNotEquals(behind, game.call(level -> guard.getTarget()));
        assertTrue(game.<Boolean>call(level -> guard.hasEffect(MobEffects.GLOWING)), "when: alert");
    }

    @Test
    void sneakingInTheDarkIsNotSeen() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, 6));
        game.run(level -> sneak(player));
        game.ticks(60);
        assertEquals(Awareness.State.CALM, state(guard), "it's night, and sneaking");
        game.run(level -> player.moveTo(SPOT.add(0, 0, 2)));
        game.ticks(4);
        assertEquals(Awareness.State.ALERT, state(guard), "right next to it");
    }

    @Test
    void onlyAttacksWhomItSpotted() {
        Mob guard = game.call(level -> Mobs.spawnAny(level, "guard", SPOT, 180));
        Mob normal = game.call(level -> Mobs.spawnAny(level, "plain_zombie", SPOT.add(4, 0, 0), 180));
        Player player = game.addPlayer(SPOT.add(2, 0, -8));
        game.run(level -> sneak(player));
        game.ticks(60);
        assertEquals(player, game.call(level -> normal.getTarget()), "a mob without senses finds the player as usual");
        assertNull(game.call(level -> guard.getTarget()), "the one with senses doesn't see them");
    }

    @Test
    void sneakAttacksHitHarder() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, -2.6));
        game.run(level -> sneak(player));
        // Both hits in the same tick: on a busy computer the server runs far ahead, and the guard loses who is behind it.
        game.run(level -> {
            guard.hurt(level.damageSources().playerAttack(player), 4);
            assertEquals(12, guard.getHealth(), 0.5, "20 - 4 x 2, a bit less because of its armor");
            assertEquals(Awareness.State.ALERT, Stealth.awarenessOf(guard).state(), "and now it knows");
            guard.invulnerableTime = 0;
            guard.hurt(level.damageSources().playerAttack(player), 4);
            assertEquals(8, guard.getHealth(), 0.6, "a normal hit");
        });
        game.ticks(1);
        assertTrue(game.<Boolean>call(level -> guard.hasEffect(MobEffects.MOVEMENT_SPEED)), "if: { spotted: true }");
    }

    @Test
    void sneakingRightBehindItIsNotNoticed() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, -40));
        game.run(level -> {
            sneak(player);
            player.moveTo(SPOT.add(0, 0, -1.5));
        });
        game.ticks(20);
        assertEquals(Awareness.State.CALM, state(guard), "close enough for a sword");
        game.run(level -> player.moveTo(SPOT.add(0, 0, -0.3)));
        game.ticks(4);
        assertEquals(Awareness.State.ALERT, state(guard), "bumped into it");
    }

    @Test
    void standingRightBehindItIsNoticedButNotThroughAWall() {
        try {
            game.run(level -> {
                for (int x = 6; x <= 10; x++) {
                    for (int y = -60; y <= -57; y++) level.setBlockAndUpdate(new BlockPos(x, y, 7), Blocks.STONE.defaultBlockState());
                }
            });
            Mob guard = still("guard", SPOT);
            game.addPlayer(SPOT.add(0, 0, -2));
            game.ticks(20);
            assertEquals(Awareness.State.CALM, state(guard), "there's a wall in between");
        } finally {
            game.run(level -> {
                for (int x = 6; x <= 10; x++) {
                    for (int y = -60; y <= -57; y++) level.setBlockAndUpdate(new BlockPos(x, y, 7), Blocks.AIR.defaultBlockState());
                }
            });
        }
        Mob other = still("guard", SPOT.add(20, 0, 0));
        game.addPlayer(SPOT.add(20, 0, -2));
        game.ticks(6);
        assertEquals(Awareness.State.ALERT, state(other));
    }

    @Test
    void aSilentKillWarnsNobody() {
        Mob guard = still("guard", SPOT);
        Mob facingAway = still("guard", SPOT.add(0, 0, 5));
        Mob watching = still("guard", SPOT.add(3, 0, -5));
        Player player = game.addPlayer(SPOT.add(0, 0, -40));
        game.run(level -> {
            sneak(player);
            player.moveTo(SPOT.add(0, 0, -1.5));
            guard.hurt(level.damageSources().playerAttack(player), 100);
            assertFalse(guard.isAlive());
            assertEquals(Awareness.State.CALM, Stealth.awarenessOf(facingAway).state(), "didn't see it");
            assertEquals(Awareness.State.SUSPICIOUS, Stealth.awarenessOf(watching).state(), "saw it fall");
            assertNull(watching.getTarget(), "but doesn't know who did it");
            assertEquals(guard.position(), Stealth.awarenessOf(watching).lookAt());
        });
    }

    @Test
    void aSurvivorWarnsItsFriends() {
        Mob guard = still("guard", SPOT);
        Mob friend = still("guard", SPOT.add(0, 0, 5));
        Player player = game.addPlayer(SPOT.add(0, 0, -40));
        game.run(level -> {
            sneak(player);
            player.moveTo(SPOT.add(0, 0, -1.5));
            guard.hurt(level.damageSources().playerAttack(player), 2);
            assertEquals(Awareness.State.ALERT, Stealth.awarenessOf(guard).state());
            assertEquals(Awareness.State.ALERT, Stealth.awarenessOf(friend).state());
        });
    }

    @Test
    void walksToANoiseWithItsOwnGoalsToo() throws Exception {
        assertEquals(List.of(), game.load("""
                guard:
                  base: zombie
                  fire-proof: true
                  despawn: false
                  senses: { search: 30 }
                  goals: [ melee, stroll, look-around ]
                """).problems());
        Mob guard = game.call(level -> Mobs.spawnAny(level, "guard", SPOT, 0));
        game.ticks(5);
        Vec3 noise = SPOT.add(0, 0, 7);
        game.run(level -> Stealth.noise(level, noise, 1, null));
        assertTrue(waitFor(400, level -> guard.position().distanceTo(noise) <= 2.5), "it goes to look");
    }

    /** Checks every tick, because the test server runs much faster than a normal one. */
    private boolean waitFor(int ticks, java.util.function.Predicate<net.minecraft.server.level.ServerLevel> done) {
        for (int i = 0; i < ticks; i++) {
            if (game.<Boolean>call(done::test)) return true;
            game.ticks(1);
        }
        return false;
    }

    @Test
    void hearsNoisesAndGoesToLook() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, -8));
        // All at once, because the game goes on in between and then it may be calm again.
        game.call(level -> {
            level.gameEvent(player, GameEvent.BLOCK_DESTROY, SPOT.add(0, 0, -8));
            Awareness awareness = Stealth.awarenessOf(guard);
            assertEquals(Awareness.State.SUSPICIOUS, awareness.state());
            assertEquals(SPOT.add(0, 0, -8), awareness.lookAt());
            assertTrue(awareness.meter() > 0, "a bit suspicious of the player");
            return null;
        });
        // A noise from a "noise" action only distracts.
        Mob other = still("guard", SPOT.add(20, 0, 0));
        game.run(level -> {
            Stealth.noise(level, SPOT.add(20, 0, 5), 1, null);
            assertEquals(Awareness.State.SUSPICIOUS, Stealth.awarenessOf(other).state());
            assertEquals(0, Stealth.awarenessOf(other).meter(), 0.001);
        });
    }

    @Test
    void callsItsFriends() {
        Mob first = still("guard", SPOT);
        Mob friend = still("guard", SPOT.add(6, 0, 0));
        Mob stranger = still("plain_zombie", SPOT.add(-6, 0, 0));
        Player player = game.addPlayer(SPOT.add(0, 0, 3));
        game.ticks(30); // at night it takes a moment, even this close
        assertEquals(Awareness.State.ALERT, state(first));
        assertEquals(Awareness.State.ALERT, state(friend), "the same kind of mob comes along");
        assertEquals(player, game.call(level -> friend.getTarget()));
        assertNull(game.call(level -> stranger.getTarget()), "not a friend");
    }

    @Test
    void hidingMakesThemSearchAndGiveUp() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, 3));
        game.ticks(30); // at night it takes a moment, even this close
        assertEquals(Awareness.State.ALERT, state(guard));
        game.run(level -> {
            // In one go: the test server runs as fast as it can, and the search is short.
            Stealth.hide(player, 200);
            assertEquals(Awareness.State.SEARCHING, Stealth.awarenessOf(guard).state());
            assertNull(guard.getTarget());
        });
        game.ticks(40);
        assertEquals(Awareness.State.CALM, state(guard), "search: 1 second, then it gives up");
        game.ticks(20);
        assertEquals(Awareness.State.CALM, state(guard), "still hidden");
    }

    @Test
    void arrowsCanDoLessThanASword() throws Exception {
        assertEquals(List.of(), game.load("""
                same: { base: zombie, health: 100, armor: 0, senses: { alarm: 0, sneak-attack: 4 } }
                less: { base: zombie, health: 100, armor: 0, senses: { alarm: 0, sneak-attack: 4, sneak-shot: 1.5 } }
                """).problems());
        Player player = game.addPlayer(SPOT.add(0, 0, -8));
        for (String id : List.of("same", "less")) {
            Mob shot = still(id, SPOT), hit = still(id, SPOT.add(3, 0, 0));
            game.run(level -> {
                shot.hurt(level.damageSources().arrow(new net.minecraft.world.entity.projectile.Arrow(level, player, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null), player), 10);
                hit.hurt(level.damageSources().playerAttack(player), 10);
                assertEquals(id.equals("same") ? 60 : 85, shot.getHealth(), 0.01, id + ", with an arrow");
                assertEquals(60, hit.getHealth(), 0.01, id + ", with a sword");
                shot.discard();
                hit.discard();
            });
        }
    }

    @Test
    void woolAndCarpetMuffleFootsteps() {
        for (Block floor : List.of(Blocks.STONE, Blocks.WHITE_CARPET, Blocks.RED_WOOL)) {
            for (boolean sprint : new boolean[]{false, true}) {
                Mob guard = still("guard", SPOT);
                // Behind it: near enough to be heard, too far to be felt. A carpet lies on the floor, other blocks are the floor.
                boolean carpet = floor == Blocks.WHITE_CARPET;
                Vec3 start = SPOT.add(-1.5, carpet ? 0.0625 : 0, -3.2);
                game.run(level -> {
                    for (int x = -3; x <= 3; x++) for (int z = -5; z <= -2; z++)
                        level.setBlockAndUpdate(BlockPos.containing(SPOT.add(x, carpet ? 0 : -1, z)), floor.defaultBlockState());
                });
                Player player = game.addPlayer(start);
                Awareness.State heard = game.call(level -> {
                    player.setSprinting(sprint);
                    for (int i = 0; i < 12; i++) player.move(MoverType.SELF, new Vec3(0.25, -0.05, 0)); // walking, as the server sees it
                    assertTrue(player.onGround());
                    return Stealth.awarenessOf(guard).state();
                });
                assertEquals(floor == Blocks.STONE ? Awareness.State.SUSPICIOUS : Awareness.State.CALM, heard, floor + (sprint ? ", running" : ", walking"));
                game.run(level -> {
                    guard.discard();
                    player.discard();
                    for (int x = -3; x <= 3; x++) for (int z = -5; z <= -2; z++) if (carpet) level.removeBlock(BlockPos.containing(SPOT.add(x, 0, z)), false);
                });
            }
        }
    }

    @Test
    void placingAndBreakingCarpetIsSilent() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(-1.5, 0, -4));
        game.run(level -> {
            for (var what : List.of(GameEvent.BLOCK_PLACE, GameEvent.BLOCK_DESTROY)) {
                level.gameEvent(what, player.position(), GameEvent.Context.of(player, Blocks.WHITE_CARPET.defaultBlockState()));
                assertEquals(Awareness.State.CALM, Stealth.awarenessOf(guard).state(), what + "");
            }
            level.gameEvent(GameEvent.BLOCK_PLACE, player.position(), GameEvent.Context.of(player, Blocks.STONE.defaultBlockState()));
            assertEquals(Awareness.State.SUSPICIOUS, Stealth.awarenessOf(guard).state(), "stone isn't");
        });
    }

    @Test
    void aHighFallOntoCarpetIsSilent() {
        for (Block floor : List.of(Blocks.STONE, Blocks.WHITE_CARPET, Blocks.RED_WOOL)) {
            Mob guard = still("guard", SPOT);
            boolean carpet = floor == Blocks.WHITE_CARPET;
            Vec3 land = SPOT.add(-1.5, carpet ? 0.0625 : 0, -4);
            BlockPos at = BlockPos.containing(SPOT.add(-1.5, carpet ? 0 : -1, -4));
            game.run(level -> level.setBlockAndUpdate(at, floor.defaultBlockState()));
            Player player = game.addPlayer(land.add(0, 0.05, 0));
            game.run(level -> {
                player.fallDistance = 6;
                player.move(MoverType.SELF, new Vec3(0, -0.2, 0));
                if (player instanceof net.minecraft.server.level.ServerPlayer online && player.fallDistance > 0) online.doCheckFallDamage(0, -0.2, 0, true);
                assertTrue(player.onGround());
                // Nothing hurts a fake player, so this is what the game says when a fall does.
                player.fallDistance = 6;
                player.gameEvent(GameEvent.ENTITY_DAMAGE);
                assertEquals(floor == Blocks.STONE ? Awareness.State.SUSPICIOUS : Awareness.State.CALM, Stealth.awarenessOf(guard).state(), floor + "");
                // Hurt by something else on a carpet is as loud as ever.
                if (carpet) {
                    player.fallDistance = 0;
                    player.gameEvent(GameEvent.ENTITY_DAMAGE);
                    assertEquals(Awareness.State.SUSPICIOUS, Stealth.awarenessOf(guard).state(), "only the landing is silent");
                }
                guard.discard();
                player.discard();
                if (carpet) level.removeBlock(at, false);
            });
        }
    }

    @Test
    void losesSightSoonerWhenToldTo() throws Exception {
        assertEquals(List.of(), game.load("""
                slow:
                  base: zombie
                  fire-proof: true
                  senses: { loses-sight: 60, search: 60 }
                quick:
                  base: zombie
                  fire-proof: true
                  senses: { loses-sight: 0.5, search: 60 }
                """).problems());
        Mob slow = still("slow", SPOT), quick = still("quick", SPOT.add(2, 0, 0));
        Player player = game.addPlayer(SPOT.add(1, 0, 4));
        game.run(level -> {
            for (Mob mob : List.of(slow, quick)) Stealth.spot(mob, Stealth.sensesOf(mob), player, false);
            player.setPos(SPOT.add(1, 0, -12)); // behind them
        });
        game.ticks(25);
        assertEquals(Awareness.State.ALERT, state(slow), "a minute");
        assertEquals(Awareness.State.SEARCHING, state(quick), "half a second");
    }

    @Test
    void creativePlayersAreLeftAlone() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, 3));
        game.run(level -> ((net.minecraft.server.level.ServerPlayer) player).setGameMode(net.minecraft.world.level.GameType.CREATIVE));
        game.ticks(20);
        assertEquals(Awareness.State.CALM, state(guard));
    }
}
