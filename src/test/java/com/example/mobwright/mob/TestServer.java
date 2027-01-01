package com.example.mobwright.mob;

import com.example.mobwright.spawner.PlacedSpawners;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Helpers for tests that need a running game. The game runs on its own thread, so all world access goes through here.
 * It stands still between the steps of a test, and only goes on in {@link #ticks}. So it doesn't matter how busy the computer is.
 */
public record TestServer(MinecraftServer server, Path folder) {
    /** The game may run until this tick. */
    private static volatile int until = Integer.MAX_VALUE;
    private static final BlockingQueue<Runnable> WORK = new LinkedBlockingQueue<>();

    static {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class, event -> {
            try {
                do {
                    Runnable work = event.getServer().getTickCount() < until ? WORK.poll() : WORK.poll(1, TimeUnit.MILLISECONDS);
                    if (work != null) work.run();
                } while (event.getServer().isRunning() && (event.getServer().getTickCount() >= until || !WORK.isEmpty()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /** NeoForge's test server starts without any worlds. The first test that needs one loads them. */
    public TestServer {
        until = Integer.MAX_VALUE;
        server.submit(() -> {
            if (server.overworld() != null) return;
            try {
                Method loadLevel = MinecraftServer.class.getDeclaredMethod("loadLevel");
                loadLevel.setAccessible(true);
                loadLevel.invoke(server);
                // Always night, or the test zombies burn.
                server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                server.overworld().setDayTime(18000);
                server.markWorldsDirty(); // otherwise the server keeps ticking its old, empty list of worlds
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }).join();
        until = 0;
    }

    /** Replaces the mob files with this text and loads it. */
    public MobLoader.Result load(String yaml) throws IOException {
        Files.createDirectories(folder.resolve("mobs"));
        Files.writeString(folder.resolve("mobs/test.yml"), yaml);
        return call(level -> Mobs.reload(server, folder));
    }

    /** Adds spawners to the mobs that are already loaded. */
    public MobLoader.Result loadSpawners(String yaml) throws IOException {
        Files.createDirectories(folder.resolve("spawners"));
        Files.writeString(folder.resolve("spawners/test.yml"), yaml);
        return call(level -> Mobs.reload(server, folder));
    }

    /** Adds NPCs to the mobs that are already loaded. */
    public MobLoader.Result loadNpcs(String yaml) throws IOException {
        Files.createDirectories(folder.resolve("npcs"));
        Files.writeString(folder.resolve("npcs/test.yml"), yaml);
        return call(level -> Mobs.reload(server, folder));
    }

    /** A pretend player that mobs and spawners notice. */
    public FakePlayer addPlayer(Vec3 position) {
        return call(level -> {
            FakePlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Tester"));
            player.moveTo(position);
            level.addNewPlayer(player);
            return player;
        });
    }

    /** Removes every mob, item, player and spawner. */
    public void cleanUp() {
        run(level -> {
            PlacedSpawners placed = PlacedSpawners.of(level);
            while (!placed.spots().isEmpty()) placed.removeNearest(placed.spots().get(0).pos, 1);
            List<Entity> all = new ArrayList<>();
            level.getAllEntities().forEach(all::add);
            all.forEach(Entity::discard);
        });
        ticks(2);
        until = Integer.MAX_VALUE;
    }

    public <T> T call(Function<ServerLevel, T> work) {
        if (server.isSameThread()) return work.apply(server.overworld());
        CompletableFuture<T> result = new CompletableFuture<>();
        WORK.add(() -> {
            try {
                result.complete(work.apply(server.overworld()));
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        return result.orTimeout(60, TimeUnit.SECONDS).join();
    }

    public void run(Consumer<ServerLevel> work) {
        call(level -> {
            work.accept(level);
            return null;
        });
    }

    /** Waits until the game has run this many more full ticks. */
    public void ticks(int amount) {
        until = server.getTickCount() + amount + 1;
        long giveUp = System.currentTimeMillis() + 20_000;
        while (server.getTickCount() < until) {
            if (System.currentTimeMillis() > giveUp) throw new AssertionError("the test server stopped ticking");
            Thread.onSpinWait();
        }
    }
}
