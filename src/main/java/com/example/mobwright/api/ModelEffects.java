package com.example.mobwright.api;

import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.effect.EffectLook;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * For other mods: lets their projectiles look like a Blockbench model from config/mobwright/models.
 * MagicSpells looks these methods up by name, so don't rename them or change what they need.
 */
public final class ModelEffects {
    /**
     * Shows a model that flies. It goes away by itself after a few ticks without {@link #fly}.
     *
     * @param spin   degrees per second
     * @param around what it spins around: forward, side or up
     * @param bright shown as if it's in full light
     */
    public static Entity launch(ServerLevel level, String model, float scale, float spin, String around, boolean bright, Vec3 position, Vec3 direction) {
        EffectLook look = new EffectLook(model, "", ItemStack.EMPTY, scale, spin, EffectLook.Around.valueOf(around.toUpperCase(Locale.ROOT)), bright);
        return EffectEntity.launch(level, look, position, direction);
    }

    /** Moves it. Call this every tick, with what {@link #launch} returned. */
    public static void fly(Entity effect, Vec3 position, Vec3 direction) {
        if (effect instanceof EffectEntity flying) flying.fly(position, direction);
    }

    private ModelEffects() {}
}
