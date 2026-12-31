package com.example.mobwright.spawning;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.TextColors;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What players see and hear when mobs from a spawner or spawn rule appear:
 * {@code effects: { particles: portal, sound: entity.evoker.prepare_summon, message: "...", warning: 3 }}.
 *
 * @param warning ticks of particles before the mobs come. 0 for none
 * @param range   players this close get the message
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public record SpawnEffects(@Nullable ParticleOptions particle, int amount, @Nullable Holder<SoundEvent> sound,
                           @Nullable String message, int warning, double range) {

    public static final SpawnEffects NONE = new SpawnEffects(null, 0, null, null, 0, 0);

    private record Waiting(ServerLevel level, List<Vec3> spots, SpawnEffects effects, long at, Runnable spawn) {}

    private static final List<Waiting> WAITING = new ArrayList<>();

    /** Shows the effects, and runs {@code spawn} now or after the warning. */
    public void spawn(ServerLevel level, List<Vec3> spots, Runnable spawn) {
        if (this == NONE) {
            spawn.run();
            return;
        }
        tell(level, spots);
        if (sound != null && !spots.isEmpty()) {
            Vec3 where = spots.getFirst();
            level.playSound(null, where.x, where.y, where.z, sound, SoundSource.HOSTILE, 1, 1);
        }
        if (warning <= 0) {
            spawn.run();
            show(level, spots, amount);
        } else {
            WAITING.add(new Waiting(level, List.copyOf(spots), this, level.getGameTime() + warning, spawn));
        }
    }

    private void show(ServerLevel level, List<Vec3> spots, int count) {
        if (particle == null) return;
        for (Vec3 spot : spots) level.sendParticles(particle, spot.x, spot.y + 0.8, spot.z, count, 0.4, 0.8, 0.4, 0.02);
    }

    private void tell(ServerLevel level, List<Vec3> spots) {
        if (message == null || spots.isEmpty()) return;
        Vec3 where = spots.getFirst();
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceTo(where) <= range) player.sendSystemMessage(TextColors.parse(Placeholders.fill(message, player, null, null)));
        }
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (WAITING.isEmpty()) return;
        for (Waiting waiting : List.copyOf(WAITING)) {
            long now = waiting.level().getGameTime();
            if (now >= waiting.at()) {
                WAITING.remove(waiting);
                waiting.spawn().run();
                waiting.effects().show(waiting.level(), waiting.spots(), waiting.effects().amount());
            } else if (now % 5 == 0) {
                waiting.effects().show(waiting.level(), waiting.spots(), Math.max(1, waiting.effects().amount() / 4));
            }
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { WAITING.clear(); }

    /** Reads {@code effects}. NONE if it isn't there. */
    public static SpawnEffects parse(ConfigNode owner, GameLookup lookup) {
        ConfigNode node = owner.get("effects");
        if (node == null) return NONE;
        if (!node.isMap()) {
            node.error("effects are written like { particles: portal, sound: entity.evoker.prepare_summon, warning: 2 }");
            return NONE;
        }
        ParticleOptions particle = null;
        int amount = 30;
        ConfigNode particles = node.get("particles");
        if (particles != null) {
            ConfigNode options = particles.asOptions("id");
            if (options.requiredText("id") != null) particle = lookup.particle(options.get("id"));
            amount = options.integer("amount", 30, 1, 1000);
            options.finish();
        }
        Holder<SoundEvent> sound = node.has("sound") ? lookup.find(node.get("sound"), BuiltInRegistries.SOUND_EVENT, "sound") : null;
        Placeholders.check(node.get("message"));
        SpawnEffects effects = new SpawnEffects(particle, amount, sound, node.text("message", null),
                (int) Math.round(node.number("warning", 0, 0, 60) * 20), node.number("message-range", 32, 1, 512));
        node.finish();
        return effects;
    }
}
