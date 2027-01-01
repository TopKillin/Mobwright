package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Needs;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.Mobs;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Something that has to be true for a skill to go off. */
@FunctionalInterface
public interface Condition {
    boolean test(SkillContext context);

    /** About the class, job or magic level of the player who uses this, or is on the other side. */
    record PlayerIs(Needs.Need need) implements Condition {
        @Override
        public boolean test(SkillContext context) {
            LivingEntity who = context.user() instanceof Player ? context.user() : context.other() instanceof Player ? context.other() : Targeter.targetOf(context);
            return need.isMet(who instanceof ServerPlayer player ? player : null);
        }
    }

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
            conditions.add(context -> context.user().getRandom().nextDouble() < chance);
        }
        ConfigNode.Amount below = node.amount("health-below");
        if (below != null) conditions.add(context -> context.user().getHealth() < health(context.user(), below));
        ConfigNode.Amount above = node.amount("health-above");
        if (above != null) conditions.add(context -> context.user().getHealth() > health(context.user(), above));
        ConfigNode.Amount targetBelow = node.amount("target-health-below");
        if (targetBelow != null) conditions.add(context -> {
            LivingEntity target = Targeter.targetOf(context);
            return target != null && target.getHealth() < health(target, targetBelow);
        });
        if (node.has("target-within")) {
            double blocks = node.requiredNumber("target-within", 0, 128);
            conditions.add(context -> {
                LivingEntity target = Targeter.targetOf(context);
                return target != null && target.distanceTo(context.user()) <= blocks;
            });
        }
        if (node.has("target-beyond")) {
            double blocks = node.requiredNumber("target-beyond", 0, 128);
            conditions.add(context -> {
                LivingEntity target = Targeter.targetOf(context);
                return target != null && target.distanceTo(context.user()) > blocks;
            });
        }
        if (node.has("players-nearby")) {
            Targeter nearby = Targeter.playersWithin(node.requiredNumber("players-nearby", 0, 128));
            conditions.add(context -> !nearby.find(context).isEmpty());
        }
        if (node.has("minions-below")) {
            int amount = node.integer("minions-below", 1, 1, 1000);
            conditions.add(context -> Minions.of(context.user()).size() < amount);
        }
        if (node.has("level-above")) {
            int level = node.integer("level-above", 1, 0, 100000);
            conditions.add(context -> levelOf(context.user()) > level);
        }
        if (node.has("level-below")) {
            int level = node.integer("level-below", 1, 1, 100000);
            conditions.add(context -> levelOf(context.user()) < level);
        }
        if (node.has("phase")) {
            List<String> phases = new ArrayList<>();
            for (ConfigNode phase : node.items("phase")) phases.add(phase.asText());
            conditions.add(context -> {
                MobData data = Mobs.memoryOf(context.user());
                return data != null && phases.contains(data.phase());
            });
        }
        if (node.has("has-effect")) {
            Holder<MobEffect> effect = lookup.find(node.get("has-effect"), BuiltInRegistries.MOB_EFFECT, "effect");
            if (effect != null) conditions.add(context -> context.user().hasEffect(effect));
        }
        flag(node, "fighting", conditions, context -> Minions.opponentOf(context.user()) != null);
        flag(node, "sees-target", conditions, context -> {
            LivingEntity target = Targeter.targetOf(context);
            return target != null && context.user().hasLineOfSight(target);
        });
        flag(node, "on-fire", conditions, context -> context.user().isOnFire());
        flag(node, "in-water", conditions, context -> context.user().isInWater());
        flag(node, "raining", conditions, context -> context.level().isRaining());
        flag(node, "sneaking", conditions, context -> context.user().isCrouching());
        flag(node, "spotted", conditions, context -> com.example.mobwright.stealth.Stealth.isSpotted(context.user()));
        flag(node, "by-player", conditions, context -> context.other() instanceof Player);
        for (Needs.Need need : Needs.read(node)) conditions.add(new PlayerIs(need));
        if (node.has("biome")) {
            Predicate<Holder<Biome>> biomes = lookup.biomes(node, "biome");
            conditions.add(context -> biomes.test(context.level().getBiome(context.user().blockPosition())));
        }
        if (node.has("time")) {
            String time = node.text("time", "day");
            switch (time) {
                case "day" -> conditions.add(context -> context.level().isDay());
                case "night" -> conditions.add(context -> context.level().isNight());
                default -> node.error("time must be day or night." + Suggest.closest(time, List.of("day", "night")));
            }
        }
        if (node.has("not")) {
            for (Condition condition : parseAll(node.get("not"), lookup)) {
                // The opposite of something that isn't checked isn't checked either.
                conditions.add(condition instanceof PlayerIs about ? new PlayerIs(about.need().opposite()) : context -> !condition.test(context));
            }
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

    /** A player's is their XP level. */
    public static int levelOf(LivingEntity user) {
        if (user instanceof net.minecraft.world.entity.player.Player player) return player.experienceLevel;
        MobData data = Mobs.memoryOf(user);
        return data == null ? 1 : data.level();
    }

    private static double health(LivingEntity entity, ConfigNode.Amount amount) {
        return amount.percent() ? entity.getMaxHealth() * amount.number() / 100 : amount.number();
    }
}
