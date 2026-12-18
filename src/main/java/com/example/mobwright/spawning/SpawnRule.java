package com.example.mobwright.spawning;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.spawner.SpawnerDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Where and when mobs appear by themselves, from config/mobwright/natural-spawns.
 *
 * @param mobs       what can come, and how likely each is compared to the others
 * @param replaces   normal mobs that this rule turns into ours. Empty: the rule brings new mobs into the world
 * @param every      ticks between two tries for each player
 * @param chance     that a try does something, or that a normal mob is replaced
 * @param maxNearby  no more come if there are already this many within {@link NaturalSpawns#NEARBY} blocks
 * @param conditions where and when
 * @param level      the level its mobs get instead of their own, or null
 */
public record SpawnRule(String id, String file, List<SpawnerDefinition.Choice> mobs, List<EntityType<?>> replaces, int every, double chance,
                        Range group, int maxNearby, SpawnConditions conditions, @Nullable Range level, SpawnEffects effects) {

    public boolean isReplacing() { return !replaces.isEmpty(); }

    public SpawnConditions.Place where() { return conditions.where(); }

    /** What's wrong with this spot and moment for this mob, in words for the player. Null if nothing is. */
    @Nullable
    public String whyNot(ServerLevel level, BlockPos pos, String mob) {
        // A normal mob that's being replaced has already passed the game's own light check.
        return conditions.whyNot(level, pos, mob, !isReplacing());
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
            for (String key : List.of("every", "group", "max-nearby", "effects")) {
                if (node.has(key)) node.get(key).error("'" + key + "' does nothing together with 'replaces', because the game decides when those mobs appear");
            }
        }
        SpawnRule rule = new SpawnRule(id, node.file(), mobs, List.copyOf(replaces),
                (int) Math.round(node.number("every", 30, 0.5, 86400) * 20), node.chance("chance", 1),
                node.range("group", 1, 1, 20), node.integer("max-nearby", 4, 1, 200), SpawnConditions.parse(node, lookup, mobs),
                node.has("level") ? node.range("level", 1, 1, 1000) : null, node.has("replaces") ? SpawnEffects.NONE : SpawnEffects.parse(node, lookup));
        node.finish();
        return rule;
    }
}
