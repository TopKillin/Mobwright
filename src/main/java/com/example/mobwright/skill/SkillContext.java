package com.example.mobwright.skill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;

/**
 * Everything a running skill knows.
 *
 * @param trigger what set it off. Null for an answer in an NPC's dialog
 * @param other the one on the other side of the event: the victim for ATTACK, the attacker for HURT and DEATH,
 *              the player for a dialog
 * @param depth how many skills led to this one (a summoned mob's spawn skill is one deeper than the summon).
 *              Used to stop mobs from setting each other off forever.
 */
public record SkillContext(Mob mob, @Nullable Trigger trigger, @Nullable LivingEntity other, int depth) {
    public ServerLevel level() { return (ServerLevel) mob.level(); }
}
