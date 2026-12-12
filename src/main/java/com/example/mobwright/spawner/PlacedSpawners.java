package com.example.mobwright.spawner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The spawners standing in one dimension of one world. Saved in the world's data folder. */
public final class PlacedSpawners extends SavedData {
    /** One spawner in the world. */
    public static final class Spot {
        public final String id;
        public final BlockPos pos;
        /** The game time at which it may spawn again. */
        long readyAt;
        /** Its living mobs and where each was last seen. They may be in a part of the world that isn't loaded. */
        final Map<UUID, BlockPos> alive = new HashMap<>();

        Spot(String id, BlockPos pos) {
            this.id = id;
            this.pos = pos;
        }

        public int aliveCount() { return alive.size(); }

        public long readyAt() { return readyAt; }
    }

    private final List<Spot> spots = new ArrayList<>();

    public static PlacedSpawners of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(PlacedSpawners::new, PlacedSpawners::read), "mobwright_spawners");
    }

    public List<Spot> spots() { return spots; }

    /** Returns false if there's already a spawner in this exact place. */
    public boolean place(String id, BlockPos pos) {
        if (spots.stream().anyMatch(spot -> spot.pos.equals(pos))) return false;
        spots.add(new Spot(id, pos.immutable()));
        setDirty();
        return true;
    }

    /** Takes away the closest spawner and returns it, or null if there is none within this many blocks. */
    @Nullable
    public Spot removeNearest(BlockPos from, double blocks) {
        Spot nearest = null;
        for (Spot spot : spots) {
            boolean inRange = spot.pos.distSqr(from) <= blocks * blocks;
            if (inRange && (nearest == null || spot.pos.distSqr(from) < nearest.pos.distSqr(from))) nearest = spot;
        }
        if (nearest != null) {
            spots.remove(nearest);
            setDirty();
        }
        return nearest;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Spot spot : spots) {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", spot.id);
            entry.putLong("pos", spot.pos.asLong());
            entry.putLong("readyAt", spot.readyAt);
            ListTag alive = new ListTag();
            spot.alive.forEach((uuid, lastSeen) -> {
                CompoundTag mob = new CompoundTag();
                mob.putUUID("uuid", uuid);
                mob.putLong("lastSeen", lastSeen.asLong());
                alive.add(mob);
            });
            entry.put("alive", alive);
            list.add(entry);
        }
        tag.put("spawners", list);
        return tag;
    }

    public static PlacedSpawners read(CompoundTag tag, HolderLookup.Provider registries) {
        PlacedSpawners placed = new PlacedSpawners();
        for (Tag element : tag.getList("spawners", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) element;
            Spot spot = new Spot(entry.getString("id"), BlockPos.of(entry.getLong("pos")));
            spot.readyAt = entry.getLong("readyAt");
            for (Tag mob : entry.getList("alive", Tag.TAG_COMPOUND)) {
                spot.alive.put(((CompoundTag) mob).getUUID("uuid"), BlockPos.of(((CompoundTag) mob).getLong("lastSeen")));
            }
            placed.spots.add(spot);
        }
        return placed;
    }
}
