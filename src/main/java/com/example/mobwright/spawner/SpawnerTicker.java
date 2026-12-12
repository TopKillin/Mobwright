package com.example.mobwright.spawner;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Mobs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;
import java.util.UUID;

/** Makes the placed spawners work. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class SpawnerTicker {
    private static final int CHECK_EVERY_TICKS = 5;

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % CHECK_EVERY_TICKS != 0) return;
        PlacedSpawners placed = PlacedSpawners.of(level);
        for (PlacedSpawners.Spot spot : List.copyOf(placed.spots())) {
            SpawnerDefinition definition = Mobs.spawners().get(spot.id);
            if (definition != null && level.isPositionEntityTicking(spot.pos)) tick(level, placed, spot, definition);
        }
    }

    private static void tick(ServerLevel level, PlacedSpawners placed, PlacedSpawners.Spot spot, SpawnerDefinition definition) {
        long now = level.getGameTime();
        countAlive(level, placed, spot);
        if (spot.alive.size() >= definition.maxAlive()) {
            // The wait starts when there is room again, so a boss is gone for the full time after it dies.
            spot.readyAt = now + definition.every();
            placed.setDirty();
            return;
        }
        if (now < spot.readyAt) return;
        if (definition.night() != null && definition.night() != level.isNight()) return;
        Vec3 center = Vec3.atBottomCenterOf(spot.pos);
        if (!level.hasNearbyAlivePlayer(center.x, center.y, center.z, definition.playersWithin())) return;

        int room = definition.maxAlive() - spot.alive.size();
        int amount = Math.min(room, definition.amount().roll(level.random));
        for (int i = 0; i < amount; i++) {
            String id = definition.pick(level.random);
            if (wouldVanish(level, id)) continue;
            Vec3 position = Mobs.findRoom(level, center, definition.radius(), Mobs.sizeOf(id));
            Mob mob = Mobs.spawnAny(level, id, position, level.random.nextFloat() * 360);
            if (mob != null) spot.alive.put(mob.getUUID(), mob.blockPosition());
        }
        spot.readyAt = now + definition.every();
        placed.setDirty();
    }

    /** On Peaceful the game removes monsters right away. */
    private static boolean wouldVanish(ServerLevel level, String id) {
        EntityType<?> type = Mobs.baseOf(id);
        return level.getDifficulty() == Difficulty.PEACEFUL && type != null && type.getCategory() == MobCategory.MONSTER;
    }

    /**
     * Updates where the mobs are, and forgets any that disappeared without us noticing, for example because the world
     * was changed with another program. Without this a spawner could wait forever for a mob that no longer exists.
     */
    private static void countAlive(ServerLevel level, PlacedSpawners placed, PlacedSpawners.Spot spot) {
        for (UUID uuid : List.copyOf(spot.alive.keySet())) {
            Entity mob = level.getEntity(uuid);
            BlockPos lastSeen = spot.alive.get(uuid);
            if (mob != null) {
                if (!mob.blockPosition().equals(lastSeen)) {
                    spot.alive.put(uuid, mob.blockPosition());
                    placed.setDirty();
                }
            } else if (level.isPositionEntityTicking(lastSeen)) {
                spot.alive.remove(uuid);
                placed.setDirty();
            }
        }
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        PlacedSpawners placed = PlacedSpawners.of(level);
        for (PlacedSpawners.Spot spot : placed.spots()) {
            if (!spot.alive.containsKey(mob.getUUID())) continue;
            Entity.RemovalReason reason = mob.getRemovalReason();
            boolean gone = reason != null && (reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION);
            if (gone) spot.alive.remove(mob.getUUID());
            else spot.alive.put(mob.getUUID(), mob.blockPosition()); // only unloaded: still alive
            placed.setDirty();
        }
    }

    private SpawnerTicker() {}
}
