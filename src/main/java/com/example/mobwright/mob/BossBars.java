package com.example.mobwright.mob;

import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.MobwrightMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Keeps the boss bars on players' screens up to date. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class BossBars {
    private record Shown(BossBar settings, ServerBossEvent bar) {}

    private static final Map<Mob, Shown> SHOWN = new IdentityHashMap<>();

    /** Called every tick for every living mob that should have a bar. */
    static void track(Mob mob, BossBar settings) {
        if (SHOWN.containsKey(mob)) return;
        ServerBossEvent bar = new ServerBossEvent(titleOf(mob, settings), settings.color(), settings.style());
        bar.setDarkenScreen(settings.darkenSky());
        SHOWN.put(mob, new Shown(settings, bar));
        update(mob, SHOWN.get(mob));
    }

    /** Everyone sees the same bar, so there's no player to say something about. */
    private static Component titleOf(Mob mob, BossBar settings) {
        return settings.title() == null ? mob.getDisplayName() : TextColors.parse(Placeholders.fill(settings.title(), null, mob, mob.getTarget()));
    }

    /** After a reload the bars are made again with the new settings. */
    static void clear() {
        SHOWN.values().forEach(shown -> shown.bar().removeAllPlayers());
        SHOWN.clear();
    }

    /** The bar this mob has right now, if any. */
    @Nullable
    static ServerBossEvent of(Mob mob) {
        Shown shown = SHOWN.get(mob);
        return shown == null ? null : shown.bar();
    }

    /**
     * Not done in the mob's own tick: when a player teleports away the mob stops ticking,
     * and its bar would stay on their screen.
     */
    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<Mob, Shown>> entries = SHOWN.entrySet().iterator(); entries.hasNext(); ) {
            Map.Entry<Mob, Shown> entry = entries.next();
            if (entry.getKey().isRemoved()) {
                entry.getValue().bar().removeAllPlayers();
                entries.remove();
            } else {
                update(entry.getKey(), entry.getValue());
            }
        }
    }

    private static void update(Mob mob, Shown shown) {
        ServerBossEvent bar = shown.bar();
        // Only sent to players when it says something else.
        if (shown.settings().title() != null && shown.settings().title().indexOf('%') >= 0) bar.setName(titleOf(mob, shown.settings()));
        bar.setProgress(Math.clamp(mob.getHealth() / mob.getMaxHealth(), 0f, 1f));
        ServerLevel level = (ServerLevel) mob.level();
        double range = shown.settings().range();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(mob) <= range * range) bar.addPlayer(player);
        }
        for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
            boolean gone = player.isRemoved() || player.level() != level;
            if (gone || player.distanceToSqr(mob) > range * range) bar.removePlayer(player);
        }
    }

    private BossBars() {}
}
