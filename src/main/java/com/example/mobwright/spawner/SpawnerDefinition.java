package com.example.mobwright.spawner;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.config.Suggest;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * One kind of spawner from config/mobwright/spawners. Where they stand is saved in each world, see {@link PlacedSpawners}.
 *
 * @param mobs          what can come out, and how likely each is compared to the others
 * @param every         ticks between spawns, only counted while there is room for more
 * @param maxAlive      how many of its mobs can be alive at once
 * @param radius        how far from the spawner they appear
 * @param playersWithin a player has to be this close for anything to happen
 * @param night         TRUE for only at night, FALSE for only by day, null for always
 */
public record SpawnerDefinition(String id, String file, List<Choice> mobs, int every, Range amount, int maxAlive,
                                double radius, double playersWithin, @Nullable Boolean night) {

    public record Choice(String mob, double weight) {}

    /** Picks a mob. One with weight 3 comes three times as often as one with weight 1. */
    public String pick(RandomSource random) {
        double roll = random.nextDouble() * mobs.stream().mapToDouble(Choice::weight).sum();
        for (Choice choice : mobs) {
            roll -= choice.weight();
            if (roll < 0) return choice.mob();
        }
        return mobs.getLast().mob();
    }

    /** Problems are noted on the node, and then the result must not be used. */
    public static SpawnerDefinition parse(String id, ConfigNode node, GameLookup lookup) {
        List<Choice> mobs = new ArrayList<>();
        if (!node.isMap()) {
            node.error("a spawner needs options under it, like 'mob: zombie'");
        } else if (node.has("mob") == node.has("mobs")) {
            node.error("write either 'mob: zombie' or 'mobs: { zombie: 3, skeleton: 1 }'");
        } else if (node.has("mob")) {
            String mob = node.text("mob", null);
            if (mob != null) {
                mobs.add(new Choice(mob, 1));
                lookup.addMobReference(node.get("mob"), mob);
            }
        } else {
            ConfigNode choices = node.get("mobs");
            if (!choices.isMap()) choices.error("write how often each mob comes, like { zombie: 3, skeleton: 1 }");
            for (String mob : choices.keys()) {
                mobs.add(new Choice(mob, choices.number(mob, 1, 0.001, 1000000)));
                lookup.addMobReference(choices.get(mob), mob);
            }
        }

        Boolean night = null;
        String time = node.text("time", null);
        if (time != null) {
            switch (time) {
                case "night" -> night = true;
                case "day" -> night = false;
                default -> node.get("time").error("time must be day or night." + Suggest.closest(time, List.of("day", "night")));
            }
        }
        int every = (int) Math.round(node.number("every", 30, 0.5, 604800) * 20);
        SpawnerDefinition definition = new SpawnerDefinition(id, node.file(), List.copyOf(mobs), every,
                node.range("amount", 1, 1, 50), node.integer("max-alive", 1, 1, 200),
                node.number("radius", 3, 0, 32), node.number("players-within", 32, 1, 128), night);
        node.finish();
        return definition;
    }
}
