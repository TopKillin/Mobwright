package com.example.mobwright.spawning;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.spawner.SpawnerDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Where and when something may appear. Spawners and spawn rules both have these. Everything is optional.
 *
 * @param mobs       the ids that count for {@code max-in-world}
 * @param biomes     null for everywhere
 * @param worlds     ids like "minecraft:the_nether". Empty for all of them
 * @param light      null: monsters from spawn rules need darkness, like normal ones, and others don't care
 * @param night      TRUE for only at night, FALSE for only by day, null for always
 * @param raining    the same for rain
 * @param fromSpawn  how far from the world's spawn point it has to be
 * @param moons      moon phases, 0 is full and 4 is new, as the game counts them. Empty for any
 * @param difficulty empty for any
 * @param minDays    the day number the game shows, counted from 0
 * @param structures null for anywhere; otherwise it has to be inside one of these
 * @param maxInWorld no more of {@code mobs} if there are already this many in all loaded worlds together. 0 for no limit
 */
public record SpawnConditions(List<String> mobs, @Nullable Predicate<Holder<Biome>> biomes, @Nullable Predicate<Holder<Biome>> notBiomes,
                              List<String> worlds, int minHeight, int maxHeight, @Nullable Range light, Place where,
                              @Nullable Boolean night, @Nullable Boolean raining, double fromSpawn, Set<Integer> moons,
                              Set<Difficulty> difficulty, int minDays, int maxDays, @Nullable Predicate<Holder<Structure>> structures,
                              int maxInWorld) {

    public enum Place { ANYWHERE, SURFACE, UNDERGROUND, WATER }

    /** The names the files use, in the game's order: 0 is a full moon. */
    public static final List<String> MOONS = List.of("full", "waning-gibbous", "last-quarter", "waning-crescent",
            "new", "waxing-crescent", "first-quarter", "waxing-gibbous");

    private static final Range DARK = new Range(0, 7);

    /**
     * What's wrong with this spot and moment for this mob, in words for the player. Null if nothing is.
     *
     * @param darkForMonsters monsters need darkness if the file doesn't say anything about light
     */
    @Nullable
    public String whyNot(ServerLevel level, BlockPos pos, String mob, boolean darkForMonsters) {
        if (!worlds.isEmpty() && !worlds.contains(level.dimension().location().toString())) return "wrong world";
        Holder<Biome> biome = level.getBiome(pos);
        if (biomes != null && !biomes.test(biome) || notBiomes != null && notBiomes.test(biome)) {
            return "wrong biome (this is " + biome.unwrapKey().map(key -> key.location().getPath()).orElse("an unknown one") + ")";
        }
        if (night != null && night != level.isNight()) return night ? "only at night" : "only by day";
        if (raining != null && raining != level.isRaining()) return raining ? "only when it rains" : "only when it's dry";
        if (!moons.isEmpty() && !moons.contains(level.getMoonPhase())) return "wrong moon (it's " + MOONS.get(level.getMoonPhase()) + ")";
        if (!difficulty.isEmpty() && !difficulty.contains(level.getDifficulty())) return "wrong difficulty (it's " + level.getDifficulty().getKey() + ")";
        long day = level.getDayTime() / 24000;
        if (day < minDays) return "too early (day " + day + " of " + minDays + ")";
        if (day > maxDays) return "too late (day " + day + ", the last is " + maxDays + ")";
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
        Range allowed = light != null ? light : monster && darkForMonsters ? DARK : null;
        if (allowed != null) {
            int now = level.getMaxLocalRawBrightness(pos);
            if (now < allowed.min()) return "too dark (light " + now + ")";
            if (now > allowed.max()) return "too much light (" + now + ")";
        }
        if (structures != null && !insideStructure(level, pos)) return "not inside a fitting structure";
        if (maxInWorld > 0) {
            int count = countInWorld(level);
            if (count >= maxInWorld) return "there are already " + count + " (max-in-world is " + maxInWorld + ")";
        }
        return null;
    }

    private boolean insideStructure(ServerLevel level, BlockPos pos) {
        // Quick test first: is any structure at all near this chunk?
        if (level.structureManager().hasAnyStructureAt(pos)) {
            for (Holder.Reference<Structure> structure : level.registryAccess().registryOrThrow(Registries.STRUCTURE).holders().toList()) {
                if (structures.test(structure) && level.structureManager().getStructureAt(pos, structure.value()).isValid()) return true;
            }
        }
        return false;
    }

    /** How many of these mobs are alive in all loaded worlds. */
    private int countInWorld(ServerLevel any) {
        int count = 0;
        for (ServerLevel level : any.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof Mob mob && mob.isAlive() && mobs.stream().anyMatch(id -> Mobs.is(mob, id))) count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------ reading

    /** Problems are noted on the node, and then the result must not be used. */
    public static SpawnConditions parse(ConfigNode node, GameLookup lookup, List<SpawnerDefinition.Choice> mobs) {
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

        Set<Integer> moons = new TreeSet<>();
        for (ConfigNode moon : node.items("moon")) {
            String text = moon.asText();
            if (text == null) continue;
            if (MOONS.contains(text)) moons.add(MOONS.indexOf(text));
            else moon.error("the moon can be " + String.join(", ", MOONS) + "." + Suggest.closest(text, MOONS));
        }
        Set<Difficulty> difficulty = new TreeSet<>();
        List<String> difficulties = List.of("peaceful", "easy", "normal", "hard");
        for (ConfigNode each : node.items("difficulty")) {
            String text = each.asText();
            if (text == null) continue;
            if (difficulties.contains(text)) difficulty.add(Difficulty.byId(difficulties.indexOf(text)));
            else each.error("difficulty can be " + String.join(", ", difficulties) + "." + Suggest.closest(text, difficulties));
        }

        int min = node.integer("min-height", -2048, -2048, 2048);
        int max = node.integer("max-height", 2048, -2048, 2048);
        if (min > max) node.error("min-height is above max-height");
        int minDays = node.integer("min-days", 0, 0, 1000000);
        int maxDays = node.integer("max-days", Integer.MAX_VALUE, 0, Integer.MAX_VALUE);
        if (minDays > maxDays) node.error("min-days is above max-days");
        return new SpawnConditions(mobs.stream().map(SpawnerDefinition.Choice::mob).distinct().toList(),
                node.has("biomes") ? lookup.biomes(node, "biomes") : null, node.has("not-biomes") ? lookup.biomes(node, "not-biomes") : null,
                List.copyOf(worlds), min, max, node.has("light") ? node.range("light", 0, 0, 15) : null, where,
                SpawnerDefinition.parseNight(node), raining, node.number("distance-from-spawn", 0, 0, 30000000), Set.copyOf(moons),
                Set.copyOf(difficulty), minDays, maxDays, node.has("structures") ? lookup.structures(node, "structures") : null,
                node.integer("max-in-world", 0, 0, 100000));
    }
}
