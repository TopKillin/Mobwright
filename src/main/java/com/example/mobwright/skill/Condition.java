package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.Mobs;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Something that has to be true for a skill to go off. */
@FunctionalInterface
public interface Condition {
    boolean test(SkillContext context);

    /** Reads an {@code if:} block. All conditions in it have to be true. */
    static List<Condition> parseAll(@Nullable ConfigNode node, GameLookup lookup) {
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
        if (below != null) conditions.add(context -> context.mob().getHealth() < health(context.mob(), below));
        ConfigNode.Amount above = node.amount("health-above");
        if (above != null) conditions.add(context -> context.mob().getHealth() > health(context.mob(), above));
        ConfigNode.Amount targetBelow = node.amount("target-health-below");
        if (targetBelow != null) conditions.add(context -> {
            LivingEntity target = Targeter.targetOf(context);
            return target != null && target.getHealth() < health(target, targetBelow);
        });
        if (node.has("target-within")) {
            double blocks = node.requiredNumber("target-within", 0, 128);
            conditions.add(context -> {
                LivingEntity target = Targeter.targetOf(context);
                return target != null && target.distanceTo(context.mob()) <= blocks;
            });
        }
        if (node.has("target-beyond")) {
            double blocks = node.requiredNumber("target-beyond", 0, 128);
            conditions.add(context -> {
                LivingEntity target = Targeter.targetOf(context);
                return target != null && target.distanceTo(context.mob()) > blocks;
            });
        }
        if (node.has("players-nearby")) {
            Targeter nearby = Targeter.playersWithin(node.requiredNumber("players-nearby", 0, 128));
            conditions.add(context -> !nearby.find(context).isEmpty());
        }
        if (node.has("minions-below")) {
            int amount = node.integer("minions-below", 1, 1, 1000);
            conditions.add(context -> Minions.of(context.mob()).size() < amount);
        }
        if (node.has("phase")) {
            List<String> phases = new ArrayList<>();
            for (ConfigNode phase : node.items("phase")) phases.add(phase.asText());
            conditions.add(context -> {
                MobData data = Mobs.dataOf(context.mob());
                return data != null && phases.contains(data.phase());
            });
        }
        if (node.has("has-effect")) {
            Holder<MobEffect> effect = lookup.find(node.get("has-effect"), BuiltInRegistries.MOB_EFFECT, "effect");
            if (effect != null) conditions.add(context -> context.mob().hasEffect(effect));
        }
        flag(node, "fighting", conditions, context -> context.mob().getTarget() != null);
        flag(node, "sees-target", conditions, context -> {
            LivingEntity target = Targeter.targetOf(context);
            return target != null && context.mob().hasLineOfSight(target);
        });
        flag(node, "on-fire", conditions, context -> context.mob().isOnFire());
        flag(node, "in-water", conditions, context -> context.mob().isInWater());
        flag(node, "raining", conditions, context -> context.level().isRaining());
        if (node.has("time")) {
            String time = node.text("time", "day");
            switch (time) {
                case "day" -> conditions.add(context -> context.level().isDay());
                case "night" -> conditions.add(context -> context.level().isNight());
                default -> node.error("time must be day or night." + Suggest.closest(time, List.of("day", "night")));
            }
        }
        if (node.has("not")) {
            for (Condition condition : parseAll(node.get("not"), lookup)) conditions.add(context -> !condition.test(context));
        }
        if (node.has("any")) {
            List<Condition> options = parseAll(node.get("any"), lookup);
            conditions.add(context -> options.stream().anyMatch(condition -> condition.test(context)));
        }
        node.finish();
        return conditions;
    }

    /** One that's written as {@code raining: true} or {@code raining: false}. */
    private static void flag(ConfigNode node, String key, List<Condition> conditions, Condition condition) {
        if (!node.has(key)) return;
        boolean wanted = node.bool(key, true);
        conditions.add(context -> condition.test(context) == wanted);
    }

    private static double health(LivingEntity entity, ConfigNode.Amount amount) {
        return amount.percent() ? entity.getMaxHealth() * amount.number() / 100 : amount.number();
    }
}
