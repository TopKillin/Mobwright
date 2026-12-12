package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Something that has to be true for a skill to go off. */
@FunctionalInterface
public interface Condition {
    boolean test(SkillContext context);

    /** Reads an {@code if:} block. All conditions in it have to be true. */
    static List<Condition> parseAll(@Nullable ConfigNode node) {
        if (node == null) return List.of();
        if (!node.isMap()) {
            node.error("conditions are written like { chance: 0.3, health-below: 50% }");
            return List.of();
        }
        List<Condition> conditions = new ArrayList<>();
        if (node.has("chance")) {
            double chance = node.chance("chance", 1);
            conditions.add(context -> context.mob().getRandom().nextDouble() < chance);
        }
        ConfigNode.Amount below = node.amount("health-below");
        if (below != null) conditions.add(context -> context.mob().getHealth() < health(context, below));
        ConfigNode.Amount above = node.amount("health-above");
        if (above != null) conditions.add(context -> context.mob().getHealth() > health(context, above));
        if (node.has("players-nearby")) {
            Targeter nearby = Targeter.playersWithin(node.requiredNumber("players-nearby", 0, 128));
            conditions.add(context -> !nearby.find(context).isEmpty());
        }
        if (node.has("time")) {
            String time = node.text("time", "day");
            switch (time) {
                case "day" -> conditions.add(context -> context.level().isDay());
                case "night" -> conditions.add(context -> context.level().isNight());
                default -> node.error("time must be day or night." + Suggest.closest(time, List.of("day", "night")));
            }
        }
        node.finish();
        return conditions;
    }

    private static double health(SkillContext context, ConfigNode.Amount amount) {
        return amount.percent() ? context.mob().getMaxHealth() * amount.number() / 100 : amount.number();
    }
}
