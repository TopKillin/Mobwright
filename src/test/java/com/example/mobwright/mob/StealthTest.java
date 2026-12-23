package com.example.mobwright.mob;

import com.example.mobwright.stealth.Awareness;
import com.example.mobwright.stealth.Stealth;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gameevent.GameEvent;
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

        Player ahead = game.addPlayer(SPOT.add(0, 0, 5));
        game.ticks(6);
        assertEquals(Awareness.State.SUSPICIOUS, state(guard), "the meter fills first");
        game.ticks(40);
        assertEquals(Awareness.State.ALERT, state(guard));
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
        assertTrue(game.<Boolean>call(level -> guard.hasEffect(MobEffects.MOVEMENT_SPEED)), "if: { spotted: true }");
    }

    @Test
    void hearsNoisesAndGoesToLook() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, -8));
        game.run(level -> level.gameEvent(player, GameEvent.BLOCK_DESTROY, SPOT.add(0, 0, -8)));
        game.call(level -> {
            Awareness awareness = Stealth.awarenessOf(guard);
            assertEquals(Awareness.State.SUSPICIOUS, awareness.state());
            assertEquals(SPOT.add(0, 0, -8), awareness.lookAt());
            assertTrue(awareness.meter() > 0, "a bit suspicious of the player");
            return null;
        });
        // A noise from a "noise" action only distracts.
        Mob other = still("guard", SPOT.add(20, 0, 0));
        game.run(level -> Stealth.noise(level, SPOT.add(20, 0, 5), 1, null));
        assertEquals(Awareness.State.SUSPICIOUS, state(other));
        assertEquals(0, game.<Float>call(level -> Stealth.awarenessOf(other).meter()), 0.001);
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
    void creativePlayersAreLeftAlone() {
        Mob guard = still("guard", SPOT);
        Player player = game.addPlayer(SPOT.add(0, 0, 3));
        game.run(level -> ((net.minecraft.server.level.ServerPlayer) player).setGameMode(net.minecraft.world.level.GameType.CREATIVE));
        game.ticks(20);
        assertEquals(Awareness.State.CALM, state(guard));
    }
}
