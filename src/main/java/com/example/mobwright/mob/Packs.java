package com.example.mobwright.mob;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.spawner.SpawnerDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Mobs that come with a mob: what it rides ({@code rides: skeleton_horse}) and the pack that follows it
 * ({@code followers: { mob: goblin, amount: 2-3 }}). Followers stay near their leader and attack whoever it fights.
 *
 * @param rides     the mob it sits on, or null
 * @param followers what can follow it. Empty for none
 */
public record Packs(@Nullable String rides, List<SpawnerDefinition.Choice> followers, Range amount, double radius) {

    public static final Packs NONE = new Packs(null, List.of(), new Range(0, 0), 3);

    /** A mount on a mount on a mount is enough. It also stops a mob that follows itself from going on forever. */
    private static final int DEEPEST = 3;

    /** Makes the mount and the followers of a mob that was just spawned. */
    void spawnFor(ServerLevel level, Mob mob, @Nullable Range forcedLevel, int depth) {
        if (depth >= DEEPEST) return;
        if (rides != null) {
            Mob mount = Mobs.spawnAny(level, rides, mob.position(), mob.getYRot(), forcedLevel, depth + 1);
            if (mount != null) {
                if (mob.isPersistenceRequired()) mount.setPersistenceRequired();
                mob.startRiding(mount, true);
            }
        }
        int count = amount.roll(level.random);
        for (int i = 0; i < count && !followers.isEmpty(); i++) {
            String id = SpawnerDefinition.pick(followers, level.random);
            Vec3 spot = Mobs.findRoom(level, mob.position(), radius, Mobs.sizeOf(id));
            Mob follower = Mobs.spawnAny(level, id, spot, mob.getYRot(), forcedLevel, depth + 1);
            if (follower == null) continue;
            Minions.setMaster(follower, mob);
            follower.setData(ModAttachments.PACK, true);
            if (mob.isPersistenceRequired()) follower.setPersistenceRequired();
            addGoals(follower);
        }
    }

    /** Followers lose these goals when they're unloaded, so they get them again every time they're loaded. */
    public static void addGoals(Mob follower) {
        if (!follower.hasData(ModAttachments.PACK)) return;
        removeGoals(follower);
        follower.goalSelector.addGoal(MobAi.extraPriority(follower, 1), new StayNear(follower));
        follower.targetSelector.addGoal(1, new HelpLeader(follower));
    }

    private static void removeGoals(Mob follower) {
        for (WrappedGoal goal : List.copyOf(follower.goalSelector.getAvailableGoals())) {
            if (goal.getGoal() instanceof StayNear) follower.goalSelector.removeGoal(goal.getGoal());
        }
        for (WrappedGoal goal : List.copyOf(follower.targetSelector.getAvailableGoals())) {
            if (goal.getGoal() instanceof HelpLeader) follower.targetSelector.removeGoal(goal.getGoal());
        }
    }

    /** Walks back to the leader when it gets too far away, unless it's fighting nearby. */
    private static final class StayNear extends Goal implements MobAi.Extra {
        private static final double FAR = 10;
        private static final double TOO_FAR = 24;
        private final Mob mob;
        private int wait;

        StayNear(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private double distance() {
            LivingEntity leader = Minions.masterOf(mob);
            return leader == null ? 0 : leader.distanceTo(mob);
        }

        @Override
        public boolean canUse() {
            double distance = distance();
            return distance > TOO_FAR || distance > FAR && mob.getTarget() == null;
        }

        @Override
        public boolean canContinueToUse() { return distance() > 4; }

        @Override
        public void start() { wait = 0; }

        /** The game runs this only every other tick, so it counts for itself. */
        @Override
        public void tick() {
            LivingEntity leader = Minions.masterOf(mob);
            if (leader != null && --wait <= 0) {
                mob.getNavigation().moveTo(leader, 1.2);
                wait = 5;
            }
        }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    /** Attacks whoever the leader is fighting. */
    private static final class HelpLeader extends Goal implements MobAi.Extra {
        private final Mob mob;

        HelpLeader(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Nullable
        private LivingEntity wanted() {
            LivingEntity leader = Minions.masterOf(mob);
            LivingEntity target = leader == null ? null : Minions.opponentOf(leader);
            return target != null && target != mob && mob.canAttack(target) && !Minions.sameSide(mob, target) ? target : null;
        }

        @Override
        public boolean canUse() { return wanted() != null && mob.getTarget() == null; }

        @Override
        public void start() { mob.setTarget(wanted()); }
    }

    // ------------------------------------------------------------------ reading

    public static Packs parse(ConfigNode mob, GameLookup lookup) {
        String rides = mob.text("rides", null);
        if (rides != null) lookup.addMobReference(mob.get("rides"), rides);
        ConfigNode node = mob.get("followers");
        if (node == null) return rides == null ? NONE : new Packs(rides, List.of(), new Range(0, 0), 3);
        List<SpawnerDefinition.Choice> followers = SpawnerDefinition.parseMobs(node, lookup, "followers");
        Packs packs = new Packs(rides, followers, node.range("amount", 1, 0, 50), node.number("radius", 3, 0, 16));
        node.finish();
        return packs;
    }
}
