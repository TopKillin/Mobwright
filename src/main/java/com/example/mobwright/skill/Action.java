package com.example.mobwright.skill;

import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/** One thing a skill can do to a target. */
@FunctionalInterface
public interface Action {
    void run(SkillContext context, Target target);

    /** Does it to every target. */
    default void runAll(SkillContext context, List<Target> targets) {
        for (Target target : targets) run(context, target);
    }

    /** One that does something once for all targets together. */
    @FunctionalInterface
    interface OnAll extends Action {
        @Override
        void runAll(SkillContext context, List<Target> targets);

        @Override
        default void run(SkillContext context, Target target) { runAll(context, List.of(target)); }
    }

    /** One that only works on mobs and players, not on places. */
    @FunctionalInterface
    interface OnMob {
        void run(SkillContext context, LivingEntity target);
    }
}
