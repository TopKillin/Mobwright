package com.example.mobwright.patrol;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.mob.MobAi;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.stealth.Awareness;
import com.example.mobwright.stealth.Stealth;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * On a mob that walks a route: which one, and how far it got. Saved with the mob. It stops for a fight or when it hears
 * something, and goes on afterwards.
 */
public final class Patrol {
    public static final Codec<Patrol> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("route").forGetter(Patrol::route),
            Codec.INT.optionalFieldOf("next", 0).forGetter(Patrol::next),
            Codec.BOOL.optionalFieldOf("back", false).forGetter(patrol -> patrol.back)
    ).apply(instance, Patrol::new));

    private final String route;
    /** The point it's walking to, or standing at. */
    private int next;
    /** Walking the route from the end to the start. */
    private boolean back;

    public Patrol(String route) { this(route, 0, false); }

    private Patrol(String route, int next, boolean back) {
        this.route = route;
        this.next = Math.max(0, next);
        this.back = back;
    }

    public String route() { return route; }

    public int next() { return next; }

    /** Goes on to the point after this one. */
    public void advance(Route route) {
        int size = route.points().size();
        if (size < 2) {
            next = 0;
        } else if (route.loop()) {
            next = (next + 1) % size;
        } else {
            if (next >= size - 1) back = true;
            else if (next <= 0) back = false;
            next += back ? -1 : 1;
        }
    }

    // ------------------------------------------------------------------ giving it to mobs

    /** Why this mob can't walk a route, in words for the player. Null if it can. */
    @Nullable
    public static String whyNot(Mob mob) {
        if (mob instanceof NpcEntity) return "NPCs have their own jobs, so they can't patrol. Use a mob";
        // Villagers, piglins and the like decide where to go in another way, which would fight with ours.
        boolean otherBrain = !mob.getBrain().getMemories().isEmpty();
        return mob instanceof PathfinderMob && !otherBrain ? null : "This kind of mob can't walk a route";
    }

    /** Lets a mob walk this route, starting at the closest point. Returns false if this kind of mob can't. */
    public static boolean assign(Mob mob, String name) {
        if (whyNot(mob) != null) return false;
        Patrol patrol = new Patrol(name);
        Route route = mob.level() instanceof ServerLevel level ? Routes.of(level).get(name) : null;
        if (route != null) {
            double closest = Double.MAX_VALUE;
            for (int i = 0; i < route.points().size(); i++) {
                double distance = route.points().get(i).pos().distToCenterSqr(mob.position());
                if (distance >= closest) continue;
                closest = distance;
                patrol.next = i;
            }
        }
        mob.setData(ModAttachments.PATROL, patrol);
        mob.setPersistenceRequired();
        addGoals(mob);
        return true;
    }

    /** Returns false if it wasn't patrolling. */
    public static boolean stop(Mob mob) {
        if (!mob.hasData(ModAttachments.PATROL)) return false;
        mob.removeData(ModAttachments.PATROL);
        addGoals(mob);
        return true;
    }

    /** Mobs lose their goals when they're unloaded, so they get this one every time they're loaded. */
    public static void addGoals(Mob mob) {
        for (WrappedGoal goal : List.copyOf(mob.goalSelector.getAvailableGoals())) {
            if (goal.getGoal() instanceof Walk) mob.goalSelector.removeGoal(goal.getGoal());
        }
        // Before strolling and looking at players, after fighting and going to look at a noise.
        if (mob.hasData(ModAttachments.PATROL)) mob.goalSelector.addGoal(MobAi.extraPriority(mob, 4), new Walk(mob));
    }

    private static final class Walk extends Goal implements MobAi.Extra {
        /** Ticks without getting closer before it tries the next point. */
        private static final int STUCK = 200;
        private static final double SPEED = 0.8;

        private final Mob mob;
        private int target = -1;
        private int waited;
        private int walkAgain;
        private int stuck;
        private double closest;

        Walk(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private Route route() {
            if (!mob.hasData(ModAttachments.PATROL) || !(mob.level() instanceof ServerLevel level)) return null;
            Route route = Routes.of(level).get(mob.getData(ModAttachments.PATROL).route());
            return route == null || route.points().isEmpty() ? null : route;
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || mob.isPassenger() || route() == null) return false;
            return Stealth.sensesOf(mob) == null || Stealth.awarenessOf(mob).state() == Awareness.State.CALM;
        }

        @Override
        public boolean canContinueToUse() { return canUse(); }

        @Override
        public void start() { target = -1; }

        /** Otherwise the game runs it only every other tick, and the waiting would take twice as long. */
        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Route route = route();
            if (route == null) return;
            Patrol patrol = mob.getData(ModAttachments.PATROL);
            if (patrol.next >= route.points().size()) patrol.next = 0; // the route got shorter
            if (target != patrol.next) {
                target = patrol.next;
                waited = 0;
                walkAgain = 0;
                stuck = 0;
                closest = Double.MAX_VALUE;
            }
            Route.Point point = route.points().get(target);
            Vec3 to = Vec3.atBottomCenterOf(point.pos());
            double distance = mob.position().distanceTo(to);
            // Once it stands there, a small push doesn't make it walk again.
            if (distance <= (waited > 0 ? 1.5 : 0.8 + mob.getBbWidth() / 2)) {
                mob.getNavigation().stop();
                Vec3 ahead = mob.getEyePosition().add(Vec3.directionFromRotation(0, point.yaw()).scale(6));
                mob.getLookControl().setLookAt(ahead.x, ahead.y, ahead.z);
                if (++waited > route.pause() && route.points().size() > 1) patrol.advance(route);
                return;
            }
            waited = 0;
            if (--walkAgain <= 0) {
                // 0: right to this block. Normally the game is happy with the one next to it.
                mob.getNavigation().moveTo(mob.getNavigation().createPath(point.pos(), 0), SPEED);
                walkAgain = 20;
            }
            if (distance < closest - 0.5) {
                closest = distance;
                stuck = 0;
            } else if (++stuck > STUCK) {
                // Something is in the way. A guard with one post just keeps trying.
                stuck = 0;
                patrol.advance(route);
            }
        }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }
}
