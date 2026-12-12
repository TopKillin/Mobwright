package com.example.mobwright.skill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * Everything a running skill knows.
 *
 * @param user who uses the skill: a custom mob, or anyone with a custom item
 * @param trigger what set it off. Null for an answer in an NPC's dialog
 * @param other the one on the other side of the event: the victim for ATTACK, the attacker for HURT and DEATH,
 *              the player for a dialog
 * @param depth how many skills led to this one (a summoned mob's spawn skill is one deeper than the summon).
 *              Used to stop mobs from setting each other off forever.
 * @param nested how many shared skills it's inside of, because one shared skill can use another
 */
public record SkillContext(LivingEntity user, @Nullable Trigger trigger, @Nullable LivingEntity other, int depth, int nested) {
    public SkillContext(LivingEntity user, @Nullable Trigger trigger, @Nullable LivingEntity other, int depth) { this(user, trigger, other, depth, 0); }

    /** The same, but inside another shared skill. */
    SkillContext deeper() { return new SkillContext(user, trigger, other, depth, nested + 1); }

    public ServerLevel level() { return (ServerLevel) user.level(); }
}
