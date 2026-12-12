package com.example.mobwright.skill;

import net.minecraft.world.entity.LivingEntity;

/** One thing a skill does. Called once for every target. */
@FunctionalInterface
public interface Action {
    void run(SkillContext context, LivingEntity target);
}
