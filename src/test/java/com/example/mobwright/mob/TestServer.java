package com.example.mobwright.mob;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Helpers for tests that need a running game. The game runs on its own thread, so all world access goes through here. */
record TestServer(MinecraftServer server, Path folder) {

    /** NeoForge's test server starts without any worlds. The first test that needs one loads them. */
    TestServer {
        server.submit(() -> {
            if (server.overworld() != null) return;
            try {
                Method loadLevel = MinecraftServer.class.getDeclaredMethod("loadLevel");
                loadLevel.setAccessible(true);
                loadLevel.invoke(server);
                server.markWorldsDirty(); // otherwise the server keeps ticking its old, empty list of worlds
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }).join();
    }

    /** Replaces the mob files with this text and loads it. */
    MobLoader.Result load(String yaml) throws IOException {
        Files.createDirectories(folder.resolve("mobs"));
        Files.writeString(folder.resolve("mobs/test.yml"), yaml);
        return call(level -> Mobs.reload(server, folder));
    }

    <T> T call(Function<ServerLevel, T> work) {
        Supplier<T> task = () -> work.apply(server.overworld());
        return server.submit(task).join();
    }

    void run(Consumer<ServerLevel> work) {
        call(level -> {
            work.accept(level);
            return null;
        });
    }

    /** Waits until the game has run this many more full ticks. */
    void ticks(int amount) {
        int until = server.getTickCount() + amount + 1;
        long giveUp = System.currentTimeMillis() + 20_000;
        while (server.getTickCount() < until) {
            if (System.currentTimeMillis() > giveUp) throw new AssertionError("the test server stopped ticking");
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
    }
}
