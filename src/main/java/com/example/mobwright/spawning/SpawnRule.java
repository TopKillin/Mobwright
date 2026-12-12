package com.example.mobwright.spawning;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.spawner.SpawnerDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where and when mobs appear by themselves, from config/mobwright/natural-spawns.
 *
 * @param mobs       what can come, and how likely each is compared to the others
 * @param replaces   normal mobs that this rule turns into ours. Empty: the rule brings new mobs into the world
 * @param every      ticks between two tries for each player
 * @param chance     that a try does something, or that a normal mob is replaced
 * @param maxNearby  no more come if there are already this many within {@link NaturalSpawns#NEARBY} blocks
 * @param biomes     null for everywhere
 * @param worlds     ids like "minecraft:the_nether". Empty for all of them
 * @param light      null: monsters need darkness, like normal ones, and others don't care
 * @param night      TRUE for only at night, FALSE for only by day, null for always
 * @param raining    the same for rain
 * @param fromSpawn  how far from the world's spawn point it has to be
 */
public record SpawnRule(String id, String file, List<SpawnerDefinition.Choice> mobs, List<EntityType<?>> replaces, int every, double chance,
                        Range group, int maxNearby, @Nullable Predicate<Holder<Biome>> biomes, @Nullable Predicate<Holder<Biome>> notBiomes,
                        List<String> worlds, int minHeight, int maxHeight, @Nullable Range light, Place where,
                        @Nullable Boolean night, @Nullable Boolean raining, double fromSpawn) {

    public enum Place { ANYWHERE, SURFACE, UNDERGROUND, WATER }

    private static final Range DARK = new Range(0, 7);

    public boolean isReplacing() { return !replaces.isEmpty(); }

    /** What's wrong with this spot and moment for this mob, in words for the player. Null if nothing is. */
    @Nullable
    public String whyNot(ServerLevel level, BlockPos pos, String mob) {
        if (!worlds.isEmpty() && !worlds.contains(level.dimension().location().toString())) return "wrong world";
        Holder<Biome> biome = level.getBiome(pos);
        if (biomes != null && !biomes.test(biome) || notBiomes != null && notBiomes.test(biome)) {
            return "wrong biome (this is " + biome.unwrapKey().map(key -> key.location().getPath()).orElse("an unknown one") + ")";
        }
        if (night != null && night != level.isNight()) return night ? "only at night" : "only by day";
        if (raining != null && raining != level.isRaining()) return raining ? "only when it rains" : "only when it's dry";
        if (pos.getY() < minHeight) return "too low";
        if (pos.getY() > maxHeight) return "too high";
        double distance = Math.sqrt(level.getSharedSpawnPos().distSqr(pos.atY(level.getSharedSpawnPos().getY())));
        if (distance < fromSpawn) return "too close to the world's spawn point (" + (int) distance + " of " + (int) fromSpawn + " blocks)";
        boolean inWater = level.getFluidState(pos).is(FluidTags.WATER);
        if (where == Place.WATER && !inWater) return "only in water";
        if (where == Place.SURFACE && !level.canSeeSky(pos)) return "only under the open sky";
        if (where == Place.UNDERGROUND && level.canSeeSky(pos)) return "only underground";
        EntityType<?> base = Mobs.baseOf(mob);
        boolean monster = base != null && base.getCategory() == MobCategory.MONSTER;
        // A normal mob that's being replaced has already passed the game's own light check.
        Range allowed = light != null ? light : monster && !isReplacing() ? DARK : null;
        if (allowed != null) {
            int now = level.getMaxLocalRawBrightness(pos);
            if (now < allowed.min()) return "too dark (light " + now + ")";
            if (now > allowed.max()) return "too much light (" + now + ")";
        }
        return null;
    }

    // ------------------------------------------------------------------ reading

    /** Problems are noted on the node, and then the result must not be used. */
    public static SpawnRule parse(String id, ConfigNode node, GameLookup lookup) {
        List<SpawnerDefinition.Choice> mobs = SpawnerDefinition.parseMobs(node, lookup, "a spawn rule");
        List<EntityType<?>> replaces = new ArrayList<>();
        for (ConfigNode each : node.items("replaces")) {
            Holder<EntityType<?>> type = lookup.find(each, BuiltInRegistries.ENTITY_TYPE, "mob");
            if (type != null) replaces.add(type.value());
        }
        if (node.has("replaces")) {
            for (String key : List.of("every", "group", "max-nearby")) {
                if (node.has(key)) node.get(key).error("'" + key + "' does nothing together with 'replaces', because the game decides when those mobs appear");
            }
        }
        List<String> worlds = new ArrayList<>();
        for (ConfigNode world : node.items("worlds")) {
            String name = lookup.world(world);
            if (name != null) worlds.add(name);
        }
        Boolean raining = null;
        String weather = node.text("weather", null);
        if (weather != null) {
            if (weather.equals("rain")) raining = true;
            else if (weather.equals("clear")) raining = false;
            else node.get("weather").error("weather must be rain or clear." + Suggest.closest(weather, List.of("rain", "clear")));
        }
        Place where = Place.ANYWHERE;
        String place = node.text("where", "anywhere");
        List<String> places = List.of("anywhere", "surface", "underground", "water");
        if (places.contains(place)) where = Place.values()[places.indexOf(place)];
        else node.get("where").error("where must be one of " + String.join(", ", places) + "." + Suggest.closest(place, places));

        int min = node.integer("min-height", -2048, -2048, 2048);
        int max = node.integer("max-height", 2048, -2048, 2048);
        if (min > max) node.error("min-height is above max-height");
        SpawnRule rule = new SpawnRule(id, node.file(), mobs, List.copyOf(replaces),
                (int) Math.round(node.number("every", 30, 0.5, 86400) * 20), node.chance("chance", 1),
                node.range("group", 1, 1, 20), node.integer("max-nearby", 4, 1, 200),
                node.has("biomes") ? lookup.biomes(node, "biomes") : null, node.has("not-biomes") ? lookup.biomes(node, "not-biomes") : null,
                List.copyOf(worlds), min, max, node.has("light") ? node.range("light", 0, 0, 15) : null, where,
                SpawnerDefinition.parseNight(node), raining, node.number("distance-from-spawn", 0, 0, 30000000));
        node.finish();
        return rule;
    }
}
