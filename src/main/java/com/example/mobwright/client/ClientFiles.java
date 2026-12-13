package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.model.ModelFiles;
import com.example.mobwright.model.SharedFiles;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.network.FilePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.profiling.InactiveProfiler;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import software.bernie.geckolib.cache.GeckoLibCache;

import javax.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * The models and skins this player's game can show: those in their own config/mobwright, and on top of them those of the server.
 * The server's are kept in the mobwright-cache folder, so they only have to be sent once.
 */
final class ClientFiles {
    private record Known(Path file, String hash) {}

    private static final Path CACHE = FMLPaths.GAMEDIR.get().resolve("mobwright-cache");
    private static final int DAYS_KEPT = 60;
    /** Only these can come from a server, so it can't replace anything else. */
    private static final String ALLOWED = "(geo|animations|textures/entity|textures/skin)/[a-z0-9_.-]+";
    /** For trying out on one computer what a player without any files gets. */
    private static final boolean IGNORE_OWN = Boolean.getBoolean("mobwright.ignoreOwnFiles");

    /** By their path in the game's resources. Replaced as a whole, because other threads look at it. */
    private static volatile Map<String, Known> shown = Map.of();
    private static volatile Map<String, Known> fromServer = Map.of();

    // The list we're working on.
    @Nullable private static FilePayloads.Files list;
    private static final Map<Integer, ByteArrayOutputStream> ARRIVING = new HashMap<>();
    private static final Set<Integer> MISSING = new HashSet<>();

    private static CompletableFuture<Void> refreshing = CompletableFuture.completedFuture(null);

    /** What to do after the files have changed. */
    private static Runnable whenChanged = () -> {};

    static void start(Runnable onChange) {
        whenChanged = onChange;
        CompletableFuture.runAsync(ClientFiles::cleanUp, Util.ioPool());
    }

    @Nullable
    static Path get(String path) {
        Known known = shown.get(path);
        return known == null ? null : known.file();
    }

    static Map<String, Path> all() {
        Map<String, Path> all = new HashMap<>();
        shown.forEach((path, known) -> all.put(path, known.file()));
        return all;
    }

    private static Map<String, Known> look() {
        Map<String, Path> own = new HashMap<>();
        if (!IGNORE_OWN) {
            own.putAll(ModelFiles.scan(MobwrightMod.folder().resolve("models")).resources());
            own.putAll(SkinFiles.scan(MobwrightMod.folder().resolve("skins")).resources());
        }
        Map<String, Known> result = new HashMap<>();
        own.forEach((path, file) -> {
            try {
                result.put(path, new Known(file, SharedFiles.hash(Files.readAllBytes(file))));
            } catch (IOException e) {
                MobwrightMod.LOGGER.error("Can't read {}", file, e);
            }
        });
        return result;
    }

    /** When the game loads all its resources (at the start, or after F3+T). It takes care of the rest itself. */
    static void lookAgain() {
        Map<String, Known> all = look();
        all.putAll(fromServer);
        shown = Map.copyOf(all);
    }

    /** Shows new and changed files without reloading everything else in the game. One at a time, so an older look can't win. */
    static CompletableFuture<Void> refresh() {
        refreshing = refreshing.thenCompose(done -> refreshNow());
        return refreshing;
    }

    private static CompletableFuture<Void> refreshNow() {
        Minecraft minecraft = Minecraft.getInstance();
        return CompletableFuture.supplyAsync(ClientFiles::look, Util.ioPool()).thenComposeAsync(all -> {
            all.putAll(fromServer);
            Map<String, Known> before = shown;
            shown = Map.copyOf(all);
            Set<String> changed = new HashSet<>(before.keySet());
            changed.addAll(all.keySet());
            changed.removeIf(path -> {
                Known old = before.get(path);
                Known now = all.get(path);
                return old != null && now != null && old.hash().equals(now.hash());
            });
            if (changed.isEmpty()) return CompletableFuture.completedFuture(null);
            return GeckoLibCache.reload(CompletableFuture::completedFuture, minecraft.getResourceManager(), InactiveProfiler.INSTANCE,
                    InactiveProfiler.INSTANCE, Util.backgroundExecutor(), minecraft).thenRunAsync(() -> {
                for (String path : changed) {
                    if (path.endsWith(".png")) minecraft.getTextureManager().release(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, path));
                }
                whenChanged.run();
                MobwrightMod.LOGGER.info("{} model and skin files are new or changed", changed.size());
            }, minecraft);
        }, minecraft).exceptionally(problem -> {
            MobwrightMod.LOGGER.error("Can't show the new models", problem);
            return null;
        });
    }

    // ------------------------------------------------------------------ from the server

    static void receive(FilePayloads.Files files) {
        if (Minecraft.getInstance().hasSingleplayerServer() && !IGNORE_OWN) {
            refresh(); // the server uses the same folders as we do
            return;
        }
        long total = 0;
        for (FilePayloads.Entry entry : files.files()) {
            total += entry.size();
            if (entry.path().matches(ALLOWED) && entry.hash().matches("[0-9a-f]{40}") && entry.size() > 0 && entry.size() <= SharedFiles.MAX_FILE) continue;
            MobwrightMod.LOGGER.warn("The server offers a file we don't want: {}", entry);
            return;
        }
        if (total > SharedFiles.MAX_TOTAL || files.files().size() > SharedFiles.MAX_FILES) {
            MobwrightMod.LOGGER.warn("The server offers too many files: {} with {} bytes", files.files().size(), total);
            return;
        }
        list = files;
        ARRIVING.clear();
        MISSING.clear();
        CompletableFuture.supplyAsync(() -> missing(files), Util.ioPool()).thenAcceptAsync(missing -> {
            if (list != files) return;
            MISSING.addAll(missing);
            if (missing.isEmpty()) use(files);
            else PacketDistributor.sendToServer(new FilePayloads.Request(files.number(), missing));
        }, Minecraft.getInstance());
    }

    private static List<Integer> missing(FilePayloads.Files files) {
        Map<String, Known> own = look();
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < files.files().size(); i++) {
            FilePayloads.Entry entry = files.files().get(i);
            Known known = own.get(entry.path());
            if ((known == null || !known.hash().equals(entry.hash())) && !isCached(entry.hash())) missing.add(i);
        }
        return missing;
    }

    private static boolean isCached(String hash) {
        Path file = CACHE.resolve(hash);
        try {
            if (!Files.exists(file) || !SharedFiles.hash(Files.readAllBytes(file)).equals(hash)) return false;
            Files.setLastModifiedTime(file, FileTime.from(Instant.now())); // still in use
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static void receive(FilePayloads.Part part) {
        if (list == null || part.number() != list.number() || !MISSING.contains(part.file())) return;
        FilePayloads.Entry entry = list.files().get(part.file());
        ByteArrayOutputStream bytes = ARRIVING.computeIfAbsent(part.file(), key -> new ByteArrayOutputStream());
        bytes.writeBytes(part.bytes());
        if (bytes.size() < entry.size()) return;
        ARRIVING.remove(part.file());
        MISSING.remove(part.file());
        byte[] whole = bytes.toByteArray();
        if (!SharedFiles.hash(whole).equals(entry.hash())) {
            MobwrightMod.LOGGER.warn("{} arrived broken", entry.path());
        } else {
            keep(entry.hash(), whole);
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && !MISSING.isEmpty()) {
            minecraft.player.displayClientMessage(Component.literal("Getting models from the server, " + MISSING.size() + " to go"), true);
        }
        if (MISSING.isEmpty()) use(list);
    }

    private static void keep(String hash, byte[] bytes) {
        try {
            Files.createDirectories(CACHE);
            Path temporary = Files.createTempFile(CACHE, "new", ".tmp");
            Files.write(temporary, bytes);
            Files.move(temporary, CACHE.resolve(hash), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't write to {}", CACHE, e);
        }
    }

    private static void use(FilePayloads.Files files) {
        Map<String, Known> result = new HashMap<>();
        for (FilePayloads.Entry entry : files.files()) {
            Path file = CACHE.resolve(entry.hash());
            // If it isn't here, it's the same as our own.
            if (Files.exists(file)) result.put(entry.path(), new Known(file, entry.hash()));
        }
        fromServer = Map.copyOf(result);
        refresh();
    }

    /** Back to our own files. */
    static void leave() {
        list = null;
        ARRIVING.clear();
        MISSING.clear();
        if (fromServer.isEmpty()) return;
        fromServer = Map.of();
        refresh();
    }

    private static void cleanUp() {
        if (!Files.isDirectory(CACHE)) return;
        Instant tooOld = Instant.now().minus(DAYS_KEPT, ChronoUnit.DAYS);
        try (Stream<Path> files = Files.list(CACHE)) {
            for (Path file : files.toList()) {
                if (Files.getLastModifiedTime(file).toInstant().isBefore(tooOld)) Files.delete(file);
            }
        } catch (IOException e) {
            MobwrightMod.LOGGER.warn("Can't tidy up {}", CACHE, e);
        }
    }

    private ClientFiles() {}
}
