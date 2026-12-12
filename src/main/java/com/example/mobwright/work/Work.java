package com.example.mobwright.work;

import net.minecraft.core.BlockPos;

import java.util.function.BooleanSupplier;

/**
 * One small thing a worker does: walk somewhere, be busy for a moment, and then it's done. Everything from picking wheat to
 * building a house is cut up into these.
 *
 * @param pos      where it happens
 * @param reach    how close it has to come, sideways
 * @param height   how far up or down it can reach
 * @param ticks    how long it takes
 * @param breaking shows cracks in the block meanwhile
 * @param still    false if it isn't needed any more, for example because someone else did it
 * @param act      what happens at the end
 * @param important it appears there if it can't find a way. Otherwise it gives up for a while
 * @param about    what it answers when you ask how the work is going
 */
public record Work(BlockPos pos, double reach, double height, int ticks, boolean breaking, BooleanSupplier still, Runnable act, String about,
                   boolean important) {
    static Work at(BlockPos pos, int ticks, boolean breaking, BooleanSupplier still, Runnable act, String about) {
        return new Work(pos.immutable(), 3, 5, ticks, breaking, still, act, about, false);
    }

    /** The same for someone with a ladder, or so it seems. */
    Work atAnyHeight() { return new Work(pos, 4.5, 1000, ticks, breaking, still, act, about, important); }

    Work asImportant() { return new Work(pos, reach, height, ticks, breaking, still, act, about, true); }
}
