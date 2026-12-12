package com.example.mobwright.faction;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.function.Predicate;

/** Goes after the nearest one that fits and that it can see. Looks as far as the mob's follow range. */
public final class HostileTargetGoal extends TargetGoal {
    private final Predicate<LivingEntity> wanted;
    @Nullable private LivingEntity found;

    public HostileTargetGoal(Mob mob, Predicate<LivingEntity> wanted) {
        super(mob, true);
        this.wanted = wanted;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (mob.getRandom().nextInt(reducedTickDelay(10)) != 0) return false; // looking around all the time would be slow
        double range = getFollowDistance();
        TargetingConditions conditions = TargetingConditions.forCombat().range(range).selector(wanted);
        found = mob.level().getNearestEntity(
                mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(range, range / 2, range),
                        target -> target != mob && wanted.test(target) && mob.isWithinRestriction(target.blockPosition())),
                conditions, mob, mob.getX(), mob.getEyeY(), mob.getZ());
        return found != null;
    }

    @Override
    public void start() {
        mob.setTarget(found);
        targetMob = mob.getTarget();
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = mob.getTarget();
        return target != null && mob.isWithinRestriction(target.blockPosition()) && super.canContinueToUse();
    }
}
