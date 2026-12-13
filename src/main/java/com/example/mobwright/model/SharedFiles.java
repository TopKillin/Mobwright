package com.example.mobwright.model;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.network.FilePayloads;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Sends the server's models and skins to players who don't have them, a little every tick, so the game doesn't stutter. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class SharedFiles {
    /** For one file, and for all of them together. Players' games don't accept more either. */
    public static final int MAX_FILE = 8 * 1024 * 1024;
    public static final int MAX_TOTAL = 128 * 1024 * 1024;
    public static final int MAX_FILES = 4000;

    /** What one player is still waiting for. */
    private static final class Waiting {
        final int number;
        final Set<Integer> asked = new HashSet<>();
        final Queue<Integer> files = new ArrayDeque<>();
        @Nullable byte[] current;
        int sent;

        Waiting(int number) { this.number = number; }
    }

    private static int number;
    private static List<FilePayloads.Entry> entries = List.of();
    private static List<Path> paths = List.of();
    private static final Map<UUID, Waiting> WAITING = new HashMap<>();

    /** Looks at the files again and tells everyone. */
    public static void update(MinecraftServer server, Path folder, ModelFiles models) {
        Map<String, Path> found = new TreeMap<>(models.resources());
        found.putAll(SkinFiles.scan(folder.resolve("skins")).resources());
        List<FilePayloads.Entry> newEntries = new ArrayList<>();
        List<Path> newPaths = new ArrayList<>();
        long total = 0;
        for (Map.Entry<String, Path> each : found.entrySet()) {
            try {
                byte[] bytes = Files.readAllBytes(each.getValue());
                if (bytes.length == 0 || each.getKey().length() > 200) continue;
                if (bytes.length > MAX_FILE || total + bytes.length > MAX_TOTAL || newEntries.size() >= MAX_FILES) {
                    MobwrightMod.LOGGER.warn("{} isn't sent to players: it's too big, or there are too many files", each.getValue());
                    continue;
                }
                total += bytes.length;
                newEntries.add(new FilePayloads.Entry(each.getKey(), hash(bytes), bytes.length));
                newPaths.add(each.getValue());
            } catch (IOException e) {
                MobwrightMod.LOGGER.error("Can't read {}", each.getValue(), e);
            }
        }
        if (newEntries.equals(entries)) return; // everyone has them already
        entries = List.copyOf(newEntries);
        paths = List.copyOf(newPaths);
        number++;
        WAITING.clear();
        server.getPlayerList().getPlayers().forEach(SharedFiles::tell);
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }

    private static void tell(ServerPlayer player) {
        if (!(player instanceof FakePlayer)) PacketDistributor.sendToPlayer(player, list());
    }

    static FilePayloads.Files list() { return new FilePayloads.Files(number, entries); }

    /** A player's game asks for files. Everything can be asked for once, so nobody can keep the server busy. */
    public static void request(ServerPlayer player, FilePayloads.Request request) {
        if (request.number() != number) return; // there's a newer list on its way
        Waiting waiting = WAITING.computeIfAbsent(player.getUUID(), key -> new Waiting(number));
        for (int file : request.files()) {
            if (file >= 0 && file < entries.size() && waiting.asked.add(file)) waiting.files.add(file);
        }
    }

    /** The next message for this player, or null if it has everything. */
    @Nullable
    static FilePayloads.Part next(UUID player) {
        Waiting waiting = WAITING.get(player);
        while (waiting != null && !waiting.files.isEmpty()) {
            int file = waiting.files.element();
            if (waiting.current == null) {
                try {
                    waiting.current = Files.readAllBytes(paths.get(file));
                } catch (IOException e) {
                    MobwrightMod.LOGGER.error("Can't read {}", paths.get(file), e);
                    waiting.current = new byte[0];
                }
                waiting.sent = 0;
                // It was changed after the last reload. The player would throw it away.
                if (waiting.current.length != entries.get(file).size()) waiting.current = new byte[0];
            }
            int end = Math.min(waiting.sent + FilePayloads.PART_SIZE, waiting.current.length);
            byte[] part = Arrays.copyOfRange(waiting.current, waiting.sent, end);
            waiting.sent = end;
            if (end == waiting.current.length) {
                waiting.files.remove();
                waiting.current = null;
            }
            if (part.length > 0) return new FilePayloads.Part(waiting.number, file, part);
        }
        return null;
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WAITING.remove(player.getUUID());
        tell(player);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) { WAITING.remove(event.getEntity().getUUID()); }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (WAITING.isEmpty()) return;
        for (Iterator<UUID> players = List.copyOf(WAITING.keySet()).iterator(); players.hasNext(); ) {
            UUID id = players.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            FilePayloads.Part part = player == null ? null : next(id);
            if (part != null) PacketDistributor.sendToPlayer(player, part);
        }
    }

    @SubscribeEvent
    static void onStop(ServerStoppedEvent event) {
        WAITING.clear();
        entries = List.of();
        paths = List.of();
    }

    private SharedFiles() {}
}
