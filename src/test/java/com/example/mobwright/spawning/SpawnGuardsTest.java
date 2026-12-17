package com.example.mobwright.spawning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.Test;

import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.*;

/** Other mods holding back natural hostile spawns in some places. */
class SpawnGuardsTest {
    @Test
    void guardsHoldBackWhereTheySaySoUntilRemoved() {
        BiPredicate<ServerLevel, BlockPos> east = (level, pos) -> pos.getX() > 0;
        BiPredicate<ServerLevel, BlockPos> broken = (level, pos) -> {
            throw new IllegalStateException("a guard that fails");
        };
        assertFalse(SpawnGuards.holdsBack(null, new BlockPos(5, 64, 0)), "no guards, nothing held back");
        SpawnGuards.add(broken);
        SpawnGuards.add(east);
        SpawnGuards.add(east);
        try {
            assertTrue(SpawnGuards.holdsBack(null, new BlockPos(5, 64, 0)), "a failing guard is skipped");
            assertFalse(SpawnGuards.holdsBack(null, new BlockPos(-5, 64, 0)));
            SpawnGuards.remove(east);
            assertFalse(SpawnGuards.holdsBack(null, new BlockPos(5, 64, 0)), "added twice, removed once: gone");
        } finally {
            SpawnGuards.remove(east);
            SpawnGuards.remove(broken);
        }
    }
}
