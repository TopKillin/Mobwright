package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;

/** Picks who a skill affects. */
@FunctionalInterface
public interface Targeter {
    List<LivingEntity> find(SkillContext context);

    Targeter SELF = context -> List.of(context.mob());

    /** Whoever hurt the mob: the one from this event, or else the last one who did. */
    Targeter ATTACKER = context -> {
        boolean known = context.trigger() == Trigger.HURT || context.trigger() == Trigger.DEATH;
        return only(known ? context.other() : context.mob().getLastHurtByMob());
    };

    /** Whoever the mob is fighting: the one it just hit, or else the one it's chasing. */
    Targeter TARGET = context ->
            only(context.trigger() == Trigger.ATTACK ? context.other() : context.mob().getTarget());

    static Targeter playersWithin(double blocks) {
        return context -> List.copyOf(context.level().getEntitiesOfClass(Player.class,
                context.mob().getBoundingBox().inflate(blocks),
                player -> player.isAlive() && !player.isSpectator() && player.distanceTo(context.mob()) <= blocks));
    }

    private static List<LivingEntity> only(@Nullable LivingEntity entity) {
        return entity == null ? List.of() : List.of(entity);
    }

    /** Reads {@code self}, {@code attacker}, {@code target} or {@code players-within: 6}. */
    @Nullable
    static Targeter parse(ConfigNode node) {
        if (node.isMap()) {
            if (!node.has("players-within")) {
                node.error("the target should be self, attacker, target or { players-within: 6 }");
                return null;
            }
            double blocks = node.requiredNumber("players-within", 0, 128);
            node.finish();
            return playersWithin(blocks);
        }
        String text = node.asText();
        if (text == null) return null;
        return switch (text) {
            case "self" -> SELF;
            case "attacker" -> ATTACKER;
            case "target" -> TARGET;
            case "players-within" -> {
                node.error("players-within needs a distance in blocks, like { players-within: 6 }");
                yield null;
            }
            default -> {
                node.error("'" + text + "' isn't a target. Use self, attacker, target or { players-within: 6 }."
                        + Suggest.closest(text, List.of("self", "attacker", "target")));
                yield null;
            }
        };
    }
}
