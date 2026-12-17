package com.example.mobwright.spawning;

import com.example.mobwright.MobwrightMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * Lets other mods keep hostile mobs from appearing by themselves in some places, for example in land a faction holds.
 * A guard answers true for "hold back here". Mobwright asks every guard before a natural spawn rule brings in a
 * hostile mob; spawners, commands and the editor aren't affected.
 *
 * Guards are plain Java types, so a mod can add one by name at runtime without building against Mobwright.
 * With no guards added, nothing changes.
 */
public final class SpawnGuards {
    private static final List<BiPredicate<ServerLevel, BlockPos>> GUARDS = new CopyOnWriteArrayList<>();

    private SpawnGuards() {}

    public static void add(BiPredicate<ServerLevel, BlockPos> guard) {
        if (!GUARDS.contains(guard)) GUARDS.add(guard);
    }

    public static void remove(BiPredicate<ServerLevel, BlockPos> guard) {
        GUARDS.remove(guard);
    }

    /** Whether any guard holds back hostile mobs at this spot. A guard that fails is skipped. */
    public static boolean holdsBack(ServerLevel level, BlockPos pos) {
        for (BiPredicate<ServerLevel, BlockPos> guard : GUARDS) {
            try {
                if (guard.test(level, pos)) return true;
            } catch (RuntimeException e) {
                MobwrightMod.LOGGER.error("A spawn guard failed; it is skipped this time", e);
            }
        }
        return false;
    }
}
