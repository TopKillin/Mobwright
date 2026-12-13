package com.example.mobwright.mob;

import com.example.mobwright.MobwrightMod;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Tells how much a hit really hurt.
 *
 * Some mods, like Mine Mine no Mi, take the health away themselves and then tell the game that the hit did 0 damage.
 * So this remembers the health from just before the hit, and compares.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class HealthLoss {
    private record Hit(LivingEntity victim, DamageSource source, float healthBefore) {}

    /** The hits going on right now, the newest first. It's more than one if a hit causes another, like thorns do. */
    private static final Deque<Hit> HITS = new ArrayDeque<>();

    private HealthLoss() {}

    /** The damage this hit did. 0 if it did nothing, for example because it was blocked. */
    public static float from(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0) return event.getNewDamage();
        for (Hit hit : HITS) {
            if (isFrom(hit, event)) return Math.max(0, hit.healthBefore() - event.getEntity().getHealth());
        }
        return 0;
    }

    private static boolean isFrom(Hit hit, LivingDamageEvent.Post event) {
        return hit.victim() == event.getEntity() && hit.source() == event.getSource();
    }

    /** First in line, so no other mod has changed the health yet. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeDamage(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (!victim.level().isClientSide) HITS.push(new Hit(victim, event.getSource(), victim.getHealth()));
    }

    /** Last in line, when everybody has asked. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterDamage(LivingDamageEvent.Post event) {
        for (Hit hit : HITS) {
            if (!isFrom(hit, event)) continue;
            HITS.remove(hit);
            return;
        }
    }

    /** Nothing should be left by now, but if a hit went wrong halfway, don't hold on to it. */
    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) { HITS.clear(); }
}
