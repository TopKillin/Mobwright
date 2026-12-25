package com.example.mobwright.patrol;

import com.example.mobwright.MobwrightMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** The patrol routes in one dimension of one world, by name. Saved in the world's data folder. Other mods can add theirs. */
public final class Routes extends SavedData {
    private final Map<String, Route> routes = new TreeMap<>();

    public static Routes of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(Routes::new, Routes::read), "mobwright_routes");
    }

    public Map<String, Route> all() { return Collections.unmodifiableMap(routes); }

    @Nullable
    public Route get(String name) { return routes.get(name); }

    /** Adds a route or changes it. Mobs that already walk it follow the new one right away. */
    public void set(String name, Route route) {
        routes.put(name, route);
        setDirty();
    }

    /** Mobs that walked it do what they normally do. Returns false if there is no such route. */
    public boolean remove(String name) {
        if (routes.remove(name) == null) return false;
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        routes.forEach((name, route) -> all.put(name, Route.CODEC.encodeStart(NbtOps.INSTANCE, route).getOrThrow()));
        tag.put("routes", all);
        return tag;
    }

    public static Routes read(CompoundTag tag, HolderLookup.Provider registries) {
        Routes routes = new Routes();
        CompoundTag all = tag.getCompound("routes");
        for (String name : all.getAllKeys()) {
            Route.CODEC.parse(NbtOps.INSTANCE, all.get(name))
                    .resultOrPartial(problem -> MobwrightMod.LOGGER.warn("Can't read patrol route {}: {}", name, problem))
                    .ifPresent(route -> routes.routes.put(name, route));
        }
        return routes;
    }
}
