package com.example.mobwright.config;

import net.minecraft.util.RandomSource;

/** A whole-number range such as "1-3". */
public record Range(int min, int max) {
    public int roll(RandomSource random) {
        return min + random.nextInt(max - min + 1);
    }
}
