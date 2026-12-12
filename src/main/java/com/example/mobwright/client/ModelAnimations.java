package com.example.mobwright.client;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;

/** Finds animations by their short name in one model's animation file. */
record ModelAnimations(ResourceLocation file) {
    /**
     * "walk" matches an animation called "walk", or one that ends in ".walk" such as
     * "animation.ember_brute.walk", which is how Blockbench likes to name them.
     * Returns the full name, or null if there's no such animation.
     */
    @Nullable
    String find(String shortName) {
        BakedAnimations animations = GeckoLibCache.getBakedAnimations().get(file);
        if (animations == null) return null;
        if (animations.animations().containsKey(shortName)) return shortName;
        for (String name : animations.animations().keySet()) {
            if (name.endsWith("." + shortName)) return name;
        }
        return null;
    }
}
