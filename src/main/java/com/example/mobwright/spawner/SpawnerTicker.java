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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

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
        countAlive(level, placed, spot, definition);
        if (spot.alive.size() >= definition.maxAlive()) {
            // The wait starts when there is room again, so a boss is gone for the full time after it dies.
            spot.readyAt = now + definition.every();
            placed.setDirty();
            return;
        }
        if (now < spot.readyAt) return;
        Vec3 center = Vec3.atBottomCenterOf(spot.pos);
        if (!level.hasNearbyAlivePlayer(center.x, center.y, center.z, definition.playersWithin())) return;
        if (whyNot(level, spot, definition) != null) return;

        int room = definition.maxAlive() - spot.alive.size();
        int amount = Math.min(room, definition.amount().roll(level.random));
        List<String> ids = new ArrayList<>();
        List<Vec3> spots = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            String id = definition.pick(level.random);
            if (wouldVanish(level, id)) continue;
            ids.add(id);
            spots.add(Mobs.findRoom(level, center, definition.radius(), Mobs.sizeOf(id)));
        }
        definition.effects().spawn(level, spots, () -> {
            for (int i = 0; i < ids.size(); i++) {
                Mob mob = Mobs.spawnAny(level, ids.get(i), spots.get(i), level.random.nextFloat() * 360, definition.level());
                if (mob != null) spot.alive.put(mob.getUUID(), mob.blockPosition());
            }
            placed.setDirty();
        });
        // The warning doesn't count as part of the wait.
        spot.readyAt = now + definition.every() + definition.effects().warning();
        placed.setDirty();
    }

    /** What keeps this spawner from working right now, in words for the player. Null if nothing does. */
    @Nullable
    public static String whyNot(ServerLevel level, PlacedSpawners.Spot spot, SpawnerDefinition definition) {
        return definition.conditions().whyNot(level, spot.pos, definition.mobs().getFirst().mob(), false);
    }

    /** On Peaceful the game removes monsters right away. */
    public static boolean wouldVanish(ServerLevel level, String id) {
        EntityType<?> type = Mobs.baseOf(id);
        return level.getDifficulty() == Difficulty.PEACEFUL && type != null && type.getCategory() == MobCategory.MONSTER;
    }

    /**
     * Updates where the mobs are, and forgets any that disappeared without us noticing, for example because the world
     * was changed with another program. Without this a spawner could wait forever for a mob that no longer exists.
     */
    private static void countAlive(ServerLevel level, PlacedSpawners placed, PlacedSpawners.Spot spot, SpawnerDefinition definition) {
        for (UUID uuid : List.copyOf(spot.alive.keySet())) {
            Entity mob = level.getEntity(uuid);
            BlockPos lastSeen = spot.alive.get(uuid);
            if (mob instanceof Mob living && definition.leash() > 0) leash(level, living, spot, definition);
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

    /**
     * A mob that went too far from its spawner forgets whom it was chasing and walks back. One that's much too far, or
     * can't find the way, is put back next to the spawner.
     */
    private static void leash(ServerLevel level, Mob mob, PlacedSpawners.Spot spot, SpawnerDefinition definition) {
        Vec3 home = Vec3.atBottomCenterOf(spot.pos);
        double distance = mob.position().distanceTo(home);
        if (distance <= definition.leash()) return;
        Entity ridden = mob.getRootVehicle();
        Mob walker = ridden instanceof Mob vehicle ? vehicle : mob;
        mob.setTarget(null);
        walker.setTarget(null);
        boolean walking = distance <= definition.leash() * 1.5 && walker.getNavigation().moveTo(home.x, home.y, home.z, 1.2);
        if (!walking) {
            Vec3 back = Mobs.findRoom(level, home, definition.radius(), walker.getType().getDimensions());
            walker.teleportTo(back.x, back.y, back.z);
            walker.getNavigation().stop();
        }
        if (definition.leashHeal()) {
            mob.setHealth(mob.getMaxHealth());
            mob.clearFire();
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
