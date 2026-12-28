package com.example.mobwright.npc;

import com.example.mobwright.faction.HostileTargetGoal;
import com.example.mobwright.mob.Mobs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** What guards and followers do, and walking back home. All of them check the NPC's job again and again, because it can change. */
final class JobGoals {
    static void addTo(NpcEntity npc) {
        npc.targetGoals().addGoal(1, new FightBack(npc));
        npc.targetGoals().addGoal(2, new HelpBoss(npc));
        npc.targetGoals().addGoal(3, new HostileTargetGoal(npc, npc::guardsAgainst));
    }

    static boolean hasBow(NpcEntity npc) { return npc.getMainHandItem().getItem() instanceof BowItem; }

    static final class Sword extends MeleeAttackGoal {
        private final NpcEntity npc;

        Sword(NpcEntity npc) {
            super(npc, 1.3, true);
            this.npc = npc;
        }

        @Override
        public boolean canUse() { return !hasBow(npc) && npc.keepDistance() == 0 && super.canUse(); }

        @Override
        public boolean canContinueToUse() { return npc.keepDistance() == 0 && super.canContinueToUse(); }
    }

    /** Stays at a distance and in sight, so its skills can do the fighting. */
    static final class Caster extends Goal {
        private final NpcEntity npc;

        Caster(NpcEntity npc) {
            this.npc = npc;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return npc.keepDistance() > 0 && !hasBow(npc) && npc.getTarget() != null && npc.getTarget().isAlive(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            LivingEntity target = npc.getTarget();
            if (target == null) return;
            npc.getLookControl().setLookAt(target, 30, 30);
            if (npc.tickCount % 10 != 0) return;
            double distance = npc.distanceTo(target);
            if (distance > npc.keepDistance() * 1.25 || !npc.hasLineOfSight(target)) {
                npc.getNavigation().moveTo(target, 1.2);
            } else if (distance < npc.keepDistance() * 0.75) {
                Vec3 away = DefaultRandomPos.getPosAway(npc, 8, 4, target.position());
                if (away != null && target.distanceToSqr(away) > distance * distance) npc.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
            } else {
                npc.getNavigation().stop();
            }
        }

        @Override
        public void stop() { npc.getNavigation().stop(); }
    }

    static final class Bow extends RangedAttackGoal {
        private final NpcEntity npc;

        Bow(NpcEntity npc) {
            super(npc, 1.2, 25, 14);
            this.npc = npc;
        }

        @Override
        public boolean canUse() { return hasBow(npc) && super.canUse(); }

        @Override
        public boolean canContinueToUse() { return hasBow(npc) && super.canContinueToUse(); }

        /** "Aggressive" is what makes it raise the bow. */
        @Override
        public void start() { npc.setAggressive(true); }

        @Override
        public void stop() {
            super.stop();
            npc.setAggressive(false);
        }
    }

    private static final class FightBack extends HurtByTargetGoal {
        private final NpcEntity npc;

        FightBack(NpcEntity npc) {
            super(npc);
            this.npc = npc;
        }

        @Override
        public boolean canUse() { return npc.fights() && npc.getLastHurtByMob() != npc.boss() && super.canUse(); }

        @Override
        public boolean canContinueToUse() {
            return npc.getTarget() != null && npc.isWithinRestriction(npc.getTarget().blockPosition()) && super.canContinueToUse();
        }
    }

    /** A follower fights whoever its boss is fighting. */
    private static final class HelpBoss extends TargetGoal {
        private static final int RECENTLY = 100;
        private final NpcEntity npc;
        @Nullable private LivingEntity found;

        HelpBoss(NpcEntity npc) {
            super(npc, false);
            this.npc = npc;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            ServerPlayer boss = npc.boss();
            if (boss == null || !npc.fights()) return false;
            found = null;
            consider(boss, boss.getLastHurtMob(), boss.getLastHurtMobTimestamp());
            consider(boss, boss.getLastHurtByMob(), boss.getLastHurtByMobTimestamp());
            return found != null;
        }

        private void consider(ServerPlayer boss, @Nullable LivingEntity other, int when) {
            if (other == null || boss.tickCount - when > RECENTLY || !npc.canAttack(other) || other == boss || other instanceof Creeper) return;
            if (other instanceof Player player && !boss.canHarmPlayer(player)) return;
            if (other instanceof TamableAnimal pet && pet.isOwnedBy(boss)) return;
            if (other instanceof NpcEntity colleague && colleague.boss() == boss) return;
            if (other.distanceTo(npc) <= getFollowDistance()) found = other;
        }

        @Override
        public void start() {
            npc.setTarget(found);
            targetMob = npc.getTarget();
            super.start();
        }
    }

    /** Stays close to the player who hired it. */
    static final class FollowBoss extends Goal {
        private static final double START = 5;
        private static final double STOP = 2.5;
        private static final double TELEPORT = 16;
        private final NpcEntity npc;

        FollowBoss(NpcEntity npc) {
            this.npc = npc;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean isFar(double limit) {
            ServerPlayer boss = npc.boss();
            return boss != null && !npc.isWaiting() && !boss.isSpectator() && boss.distanceToSqr(npc) > limit * limit;
        }

        @Override
        public boolean canUse() { return isFar(START); }

        @Override
        public boolean canContinueToUse() { return isFar(STOP); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            ServerPlayer boss = npc.boss();
            if (boss == null) return;
            npc.getLookControl().setLookAt(boss, 30, 30);
            if (npc.tickCount % 10 != 0) return;
            if (isFar(TELEPORT)) {
                Vec3 spot = Mobs.findRoom((ServerLevel) npc.level(), boss.position(), 3, npc.getDimensions(npc.getPose()));
                // Its boss may be flying or swimming. Then it waits until there's ground to stand on.
                if (!spot.equals(boss.position())) npc.appearAt(spot);
            } else {
                npc.getNavigation().moveTo(boss, 1.3);
            }
        }

        @Override
        public void stop() { npc.getNavigation().stop(); }
    }

    /** After a fight, or when its job is done. If it can't find the way for a while, it just appears there. */
    static final class GoHome extends Goal {
        private static final double TOO_FAR_TO_WALK = 32;
        private static final int PATIENCE = 400;
        private final NpcEntity npc;
        private int tries;

        GoHome(NpcEntity npc) {
            this.npc = npc;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private double distance() {
            BlockPos home = npc.home();
            return home == null || npc.isHired() || npc.getTarget() != null ? 0 : Math.sqrt(npc.distanceToSqr(Vec3.atBottomCenterOf(home)));
        }

        @Override
        public boolean canUse() { return distance() > npc.wanderRange() + 1; }

        @Override
        public boolean canContinueToUse() { return distance() > Math.max(0.7, npc.wanderRange()); }

        @Override
        public void start() { tries = 0; }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Vec3 home = Vec3.atBottomCenterOf(npc.home());
            if (++tries > PATIENCE || distance() > TOO_FAR_TO_WALK) npc.appearAt(home);
            else if (tries % 20 == 1) npc.getNavigation().moveTo(home.x, home.y, home.z, 1);
        }

        @Override
        public void stop() { npc.getNavigation().stop(); }
    }

    private JobGoals() {}
}
