package com.example.mobwright.model;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.mob.MobLoader;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import com.example.mobwright.network.FilePayloads;
import io.netty.buffer.Unpooled;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What the server does with models: reading the options, knowing where the bones are, and sending the files. */
@ExtendWith(EphemeralTestServerProvider.class)
class ModelTest {
    private static final Vec3 SPOT = new Vec3(0.5, -60, 0.5);

    private TestServer game;
    private Path models;
    @TempDir Path folder;

    @BeforeEach
    void start(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        models = Files.createDirectories(folder.resolve("models"));
        for (String file : List.of("ember_brute.geo.json", "ember_brute.animation.json", "ember_brute.png")) {
            try (InputStream in = getClass().getResourceAsStream("/examples/models/" + file)) {
                Files.copy(in, models.resolve(file));
            }
        }
    }

    @AfterEach
    void stop() { game.cleanUp(); }

    private Mob spawn(String options) throws Exception {
        MobLoader.Result result = game.load("brute:\n  base: zombie\n" + options);
        assertEquals(List.of(), result.problems());
        return game.call(level -> {
            Mob mob = Mobs.spawn(level, result.mobs().get("brute"), SPOT, 0);
            mob.setNoAi(true);
            return mob;
        });
    }

    private void assertProblem(String options, String message) throws Exception {
        MobLoader.Result result = game.load("brute:\n  base: zombie\n" + options);
        assertTrue(result.problems().stream().anyMatch(problem -> problem.toString().contains(message)), result.problems().toString());
    }

    @Test
    void readsTheOptionsAndPlayersGetTheSame() throws Exception {
        Mob mob = spawn("""
                  model: ember_brute
                  animations: { walk: slam, attack: [attack, swipe], hurt: none }
                  attach:
                    right_hand: { item: stick, scale: 2, rotate: [10, 20, 30] }
                    head: [ head, { particle: flame, move: [0, 9, 0] } ]
                """);
        ModelLook sent = mob.getData(ModAttachments.MODEL);
        ModelLook look = game.call(level -> {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
            ModelLook.CODEC.encode(buffer, sent);
            ModelLook received = ModelLook.CODEC.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return received;
        });
        assertEquals("ember_brute", look.model());
        assertEquals(Map.of("walk", List.of("slam"), "attack", List.of("attack", "swipe"), "hurt", List.of()), look.animations());

        Map<String, List<ModelLook.Attached>> byBone = new HashMap<>();
        look.attached().forEach(each -> byBone.computeIfAbsent(each.bone(), key -> new ArrayList<>()).add(each));
        ModelLook.Attached stick = byBone.get("right_hand").getFirst();
        assertEquals(1, byBone.get("right_hand").size(), "it replaces the normal hand");
        assertTrue(stick.stack(mob).is(Items.STICK));
        assertEquals(2, stick.scale());
        assertEquals(new Vec3(10, 20, 30), stick.rotate());
        assertEquals("offhand", byBone.get("left_hand").getFirst().slot(), "the other hand still works by itself");
        assertEquals("head", byBone.get("head").get(0).slot());
        assertEquals(ParticleTypes.FLAME, byBone.get("head").get(1).particle().orElseThrow());
    }

    @Test
    void namesWithoutOptionsAreEnough() throws Exception {
        ModelLook look = spawn("  model: ember_brute\n  equipment: { hand: iron_axe }\n").getData(ModAttachments.MODEL);
        assertTrue(look.animations().isEmpty());
        assertEquals(2, look.attached().size());
        assertTrue(spawn("  health: 5\n").getData(ModAttachments.MODEL).isNone());
    }

    @Test
    void pointsOutNamesThatTheModelDoesntHave() throws Exception {
        assertProblem("  model: ember_brut\n", "Did you mean 'ember_brute'?");
        assertProblem("  model: ember_brute\n  animations: { wlak: slam }\n", "Did you mean 'walk'?");
        assertProblem("  model: ember_brute\n  animations: { walk: slma }\n", "Did you mean 'slam'?");
        assertProblem("  model: ember_brute\n  attach: { rigt_hand: stick }\n", "Did you mean 'right_hand'?");
        assertProblem("  model: ember_brute\n  attach: { head: { item: stick, rotate: 5 } }\n", "three numbers");
        assertProblem("  attach: { head: stick }\n", "together with 'model:'");
    }

    @Test
    void knowsWhereTheHandsAre() throws Exception {
        Mob mob = spawn("  model: ember_brute\n  scale: 2\n");
        game.run(level -> {
            mob.yBodyRot = 0; // looks to the south, so its right is in the west
            // The pivot is 9 pixels to the right and 10.5 up.
            assertClose(SPOT.add(-18 / 16.0, 21 / 16.0, 0), Bones.position(mob, "right_hand"));
            mob.yBodyRot = 90; // west, so its right is in the north
            assertClose(SPOT.add(0, 21 / 16.0, -18 / 16.0), Bones.position(mob, "right_hand"));
            // The neck is 2 pixels to the front.
            assertClose(SPOT.add(-4 / 16.0, 3, 0), Bones.position(mob, "head"));
        });
        Mob plain = spawn("  health: 5\n");
        game.run(level -> {
            plain.yBodyRot = 0;
            Vec3 hand = Bones.position(plain, "right_hand");
            assertTrue(hand.x < SPOT.x && hand.z > SPOT.z, hand.toString());
        });
    }

    private static void assertClose(Vec3 expected, Vec3 actual) { assertTrue(expected.distanceTo(actual) < 0.01, expected + " and " + actual); }

    @Test
    void sendsFilesInPartsAndOnlyOnce() throws Exception {
        byte[] big = new byte[200_000]; // needs four parts
        new Random(1).nextBytes(big);
        Files.write(models.resolve("ember_brute.png"), big);
        game.load("a:\n  base: zombie\n");
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            FilePayloads.Files list = SharedFiles.list();
            assertEquals(List.of("animations/ember_brute.animation.json", "geo/ember_brute.geo.json", "textures/entity/ember_brute.png"),
                    list.files().stream().map(FilePayloads.Entry::path).toList());
            SharedFiles.request(player, new FilePayloads.Request(list.number() - 1, List.of(0)));
            assertNull(SharedFiles.next(player.getUUID()), "that was about an older list");

            SharedFiles.request(player, new FilePayloads.Request(list.number(), List.of(2, 0, 2, -1, 99)));
            Map<Integer, ByteArrayOutputStream> received = new HashMap<>();
            int parts = 0;
            for (FilePayloads.Part part = SharedFiles.next(player.getUUID()); part != null; part = SharedFiles.next(player.getUUID())) {
                received.computeIfAbsent(part.file(), key -> new ByteArrayOutputStream()).writeBytes(part.bytes());
                parts++;
            }
            assertEquals(5, parts);
            assertEquals(2, received.size());
            assertArrayEquals(big, received.get(2).toByteArray());
            assertEquals(list.files().get(0).hash(), SharedFiles.hash(received.get(0).toByteArray()));

            SharedFiles.request(player, new FilePayloads.Request(list.number(), List.of(2)));
            assertNull(SharedFiles.next(player.getUUID()), "it already had that one");
        });
        int number = SharedFiles.list().number();
        game.load("b:\n  base: zombie\n");
        assertEquals(number, SharedFiles.list().number(), "no new list if the files are the same");
        Files.write(models.resolve("ember_brute.png"), new byte[]{1, 2, 3});
        game.load("b:\n  base: zombie\n");
        assertEquals(number + 1, SharedFiles.list().number());
    }
}
