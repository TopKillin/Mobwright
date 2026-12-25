package com.example.mobwright.mob;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.faction.HostileTargetGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * How a custom mob behaves. The game lets every mob have two lists of goals: things to do, and who to attack.
 * Higher in the list is more important. A list that isn't in the mob's file stays like it is for the normal mob, and
 * "base" in a list stands for everything the normal mob does.
 *
 * @param meleeDamage for mobs that normally don't attack, like a cow
 */
public record MobAi(@Nullable List<Maker> goals, @Nullable List<Maker> targets, boolean threat, double meleeDamage) {
    public static final MobAi NORMAL = new MobAi(null, null, false, 0);

    /** Creates a goal for one mob. Null if this kind of mob can't do it. */
    @FunctionalInterface
    public interface Maker {
        @Nullable
        Goal make(Mob mob);
    }

    @FunctionalInterface
    private interface Reader {
        Maker read(ConfigNode options, GameLookup lookup, double meleeDamage);
    }

    /** Goals that come from something else than the "goals" and "targets" in the file. They always stay. */
    public interface Extra {}

    /** @param mainOption so "melee: 1.2" works as well as "melee: { speed: 1.2 }" */
    private record Type(String mainOption, Reader reader) {}

    /** Not a goal itself: the place in the list where the normal mob's own goals go. */
    private static final Maker BASE = mob -> null;
    private static final int FAR = 10_000;

    private static final Map<String, Type> GOALS = new LinkedHashMap<>();
    private static final Map<String, Type> TARGETS = new LinkedHashMap<>();

    static {
        GOALS.put("base", new Type("", (options, lookup, damage) -> BASE));
        GOALS.put("swim", new Type("", (options, lookup, damage) -> FloatGoal::new));
        GOALS.put("melee", new Type("speed", (options, lookup, damage) -> {
            double speed = speed(options, 1);
            return walker(mob -> new Melee(mob, speed, damage));
        }));
        GOALS.put("shoot", new Type("range", (options, lookup, damage) -> {
            float range = (float) options.number("range", 15, 1, 64);
            int every = Math.max(1, (int) (options.number("every", 2, 0.1, 60) * 20));
            double speed = speed(options, 1);
            return mob -> mob instanceof RangedAttackMob shooter ? new RangedAttackGoal(shooter, speed, every, range) : null;
        }));
        GOALS.put("keep-distance", new Type("blocks", (options, lookup, damage) -> {
            double blocks = options.number("blocks", 8, 1, 32);
            double speed = speed(options, 1.2);
            return walker(mob -> new KeepDistance(mob, blocks, speed));
        }));
        GOALS.put("leap", new Type("strength", (options, lookup, damage) -> {
            float strength = (float) options.number("strength", 0.4, 0.1, 2);
            return mob -> new LeapAtTargetGoal(mob, strength);
        }));
        GOALS.put("avoid-players", new Type("blocks", (options, lookup, damage) -> {
            float blocks = (float) options.number("blocks", 8, 1, 32);
            double speed = speed(options, 1.2);
            return walker(mob -> new AvoidEntityGoal<>(mob, Player.class, blocks, speed, speed));
        }));
        GOALS.put("panic", new Type("speed", (options, lookup, damage) -> {
            double speed = speed(options, 1.4);
            return walker(mob -> new PanicGoal(mob, speed));
        }));
        GOALS.put("follow-master", new Type("blocks", (options, lookup, damage) -> {
            double blocks = options.number("blocks", 6, 1, 32);
            double speed = speed(options, 1.2);
            return mob -> new FollowMaster(mob, blocks, speed);
        }));
        GOALS.put("stay-near-home", new Type("blocks", (options, lookup, damage) -> {
            int blocks = options.integer("blocks", 16, 1, 128);
            return walker(mob -> {
                MobData data = Mobs.dataOf(mob);
                BlockPos home = data == null ? mob.blockPosition() : data.home(mob);
                mob.restrictTo(home, blocks);
                return new MoveTowardsRestrictionGoal(mob, 1);
            });
        }));
        GOALS.put("stroll", new Type("speed", (options, lookup, damage) -> {
            double speed = speed(options, 0.8);
            return walker(mob -> new WaterAvoidingRandomStrollGoal(mob, speed));
        }));
        GOALS.put("look-at-players", new Type("blocks", (options, lookup, damage) -> {
            float blocks = (float) options.number("blocks", 8, 1, 64);
            return mob -> new LookAtPlayerGoal(mob, Player.class, blocks);
        }));
        GOALS.put("look-around", new Type("", (options, lookup, damage) -> RandomLookAroundGoal::new));

        TARGETS.put("base", new Type("", (options, lookup, damage) -> BASE));
        TARGETS.put("attackers", new Type("", (options, lookup, damage) -> walker(mob -> new HurtByTargetGoal(mob))));
        TARGETS.put("top-threat", new Type("", (options, lookup, damage) -> Threat.TargetGoal::new));
        TARGETS.put("players", nearest((mob, other) -> other instanceof Player));
        TARGETS.put("faction-enemies", nearest(Factions::isHostile));
        TARGETS.put("monsters", nearest((mob, other) -> Mobs.isMonster(other)));
        TARGETS.put("animals", nearest((mob, other) -> other instanceof Animal));
        TARGETS.put("villagers", nearest((mob, other) -> other instanceof AbstractVillager));
        TARGETS.put("masters-target", new Type("", (options, lookup, damage) -> mob -> new MastersTarget(mob, false)));
        TARGETS.put("mobs", new Type("ids", (options, lookup, damage) -> {
            Set<String> ids = lookup.mobIds(options, "ids");
            if (ids.isEmpty()) options.error("which mobs? Write it like - mobs: [zombie, goblin]");
            return mob -> new HostileTargetGoal(mob, other -> other instanceof Mob prey && ids.stream().anyMatch(id -> Mobs.is(prey, id)));
        }));
    }

    private static double speed(ConfigNode options, double normally) { return options.number("speed", normally, 0.1, 5); }

    /** Most goals only work for mobs that find their way around. Slimes and ghasts for example don't. */
    private static Maker walker(java.util.function.Function<PathfinderMob, Goal> maker) {
        return mob -> mob instanceof PathfinderMob walker ? maker.apply(walker) : null;
    }

    private static Type nearest(java.util.function.BiPredicate<Mob, LivingEntity> wanted) {
        return new Type("", (options, lookup, damage) -> mob -> new HostileTargetGoal(mob, other -> wanted.test(mob, other)));
    }

    // ------------------------------------------------------------------ reading

    static MobAi parse(ConfigNode node, GameLookup lookup) {
        double damage = node.number("damage", 3, 0, 100000);
        return new MobAi(readList(node, "goals", GOALS, lookup, damage), readList(node, "targets", TARGETS, lookup, damage),
                node.bool("threat", false), damage);
    }

    @Nullable
    private static List<Maker> readList(ConfigNode node, String key, Map<String, Type> types, GameLookup lookup, double damage) {
        if (!node.has(key)) return null;
        List<Maker> makers = new ArrayList<>();
        for (ConfigNode item : node.items(key)) {
            String name = item.isMap() && item.keys().size() == 1 ? item.keys().get(0) : item.isMap() ? null : item.asText();
            if (name == null) {
                if (item.isMap()) item.error("each one needs its own '-'");
                continue;
            }
            Type type = types.get(name);
            if (type == null) {
                item.error("there is no '" + name + "' for " + key + "." + Suggest.closest(name, types.keySet())
                        + " Available: " + String.join(", ", types.keySet()));
                continue;
            }
            // Just a name is the same as a name with no options.
            ConfigNode options = item.isMap() ? item.get(name).asOptions(type.mainOption()) : item.empty();
            Maker maker = type.reader().read(options, lookup, damage);
            if (maker == BASE && makers.contains(BASE)) item.error("'base' can only be in the list once");
            makers.add(maker);
            options.finish();
        }
        return List.copyOf(makers);
    }

    /** For the editor. */
    public static Set<String> goalNames() { return GOALS.keySet(); }

    public static Set<String> targetNames() { return TARGETS.keySet(); }

    /**
     * How important a goal of ours is for this mob. Mobs with their own list need another number, or strolling around
     * would come first.
     *
     * @param normally for mobs that still have their normal goals
     */
    public static int extraPriority(Mob mob, int normally) {
        MobDefinition definition = Mobs.definitionOf(mob);
        return definition != null && definition.ai().replacesGoals() ? normally - 2 * FAR : normally;
    }

    /** True if the file gives it an attack, even if the normal mob has none. */
    boolean replacesGoals() { return goals != null; }

    // ------------------------------------------------------------------ using

    /** Gives a mob these goals. Can be called again after a reload. */
    void apply(Mob mob) {
        Changes changes = mob.getData(ModAttachments.AI_CHANGES);
        if (goals != null) mob.clearRestriction();
        replace(mob, mob.goalSelector, changes.goals, goals == null ? List.of() : goals, goals == null);

        List<Maker> wanted = new ArrayList<>();
        if (threat) wanted.add(Threat.TargetGoal::new);
        if (targets != null) wanted.addAll(targets);
        int base = targets == null ? wanted.size() : wanted.indexOf(BASE);
        if (base >= 0) {
            // Summoned with a player's item: it helps that player.
            wanted.add(base, each -> new MastersTarget(each, true));
            wanted.add(base + 1, each -> new HostileTargetGoal(each, other -> Factions.isHostile(each, other)));
        }
        replace(mob, mob.targetSelector, changes.targets, wanted, targets == null);
    }

    /** What we did to a mob's goals, so it can be undone when its file changes. Not saved: a loaded mob starts fresh. */
    public static final class Changes {
        private static final class Part {
            final List<Goal> added = new ArrayList<>();
            final List<WrappedGoal> removed = new ArrayList<>();
            boolean onlyOurs;

            void removeOthers(GoalSelector selector) {
                if (!onlyOurs || selector.getAvailableGoals().size() == added.size()) return;
                for (WrappedGoal goal : List.copyOf(selector.getAvailableGoals())) {
                    if (goal.getGoal() instanceof Extra || added.contains(goal.getGoal())) continue;
                    removed.add(goal);
                    selector.removeGoal(goal.getGoal());
                }
            }
        }

        private final Part goals = new Part();
        private final Part targets = new Part();

        /** Bosses of other mods get their goals when they first move, or later in a fight. Called every tick. */
        void removeOthers(Mob mob) {
            goals.removeOthers(mob.goalSelector);
            targets.removeOthers(mob.targetSelector);
        }
    }

    /** @param keep keeps the normal goals, even if {@link #BASE} isn't in the list. Ours come first then. */
    private static void replace(Mob mob, GoalSelector selector, Changes.Part changes, List<Maker> makers, boolean keep) {
        changes.added.forEach(selector::removeGoal);
        changes.added.clear();
        changes.onlyOurs = !keep && !makers.contains(BASE);
        if (changes.onlyOurs) {
            changes.removeOthers(selector);
        } else {
            changes.removed.forEach(goal -> selector.addGoal(goal.getPriority(), goal.getGoal()));
            changes.removed.clear();
        }
        // Far away from the numbers that normal mobs use. Bosses of other mods add and remove goals during a fight, so
        // theirs have to stay exactly as they are. Lower is more important.
        int priority = -FAR;
        for (Maker maker : makers) {
            if (maker == BASE) {
                priority = FAR;
                continue;
            }
            Goal goal = maker.make(mob);
            if (goal != null) {
                selector.addGoal(priority, goal);
                changes.added.add(goal);
            }
            priority++;
        }
    }

    // ------------------------------------------------------------------ our own goals

    /** Walks up to its target and hits it. Also works for mobs that normally never attack. */
    private static final class Melee extends MeleeAttackGoal {
        private final double damage;

        Melee(PathfinderMob mob, double speed, double damage) {
            super(mob, speed, true);
            this.damage = damage;
        }

        @Override
        protected void checkAndPerformAttack(LivingEntity target) {
            if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
                super.checkAndPerformAttack(target);
            } else if (canPerformAttack(target)) {
                resetAttackCooldown();
                mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                target.hurt(mob.damageSources().mobAttack(mob), (float) damage);
            }
        }
    }

    /** Backs off when its target comes too close. */
    private static final class KeepDistance extends Goal {
        private final PathfinderMob mob;
        private final double blocks;
        private final double speed;

        KeepDistance(PathfinderMob mob, double blocks, double speed) {
            this.mob = mob;
            this.blocks = blocks;
            this.speed = speed;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = mob.getTarget();
            if (target == null || target.distanceTo(mob) >= blocks) return false;
            Vec3 away = DefaultRandomPos.getPosAway(mob, 10, 5, target.position());
            return away != null && target.distanceToSqr(away) > target.distanceToSqr(mob)
                    && mob.getNavigation().moveTo(away.x, away.y, away.z, speed);
        }

        @Override
        public boolean canContinueToUse() { return mob.getTarget() != null && !mob.getNavigation().isDone(); }

        @Override
        public void tick() { mob.getLookControl().setLookAt(mob.getTarget(), 30, 30); }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    private static final class FollowMaster extends Goal {
        private final Mob mob;
        private final double blocks;
        private final double speed;

        FollowMaster(Mob mob, double blocks, double speed) {
            this.mob = mob;
            this.blocks = blocks;
            this.speed = speed;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean isFar(double limit) {
            LivingEntity master = Minions.masterOf(mob);
            return master != null && master.distanceToSqr(mob) > limit * limit;
        }

        @Override
        public boolean canUse() { return isFar(blocks); }

        @Override
        public boolean canContinueToUse() { return isFar(Math.max(2, blocks / 2)); }

        @Override
        public void tick() {
            LivingEntity master = Minions.masterOf(mob);
            if (master != null && mob.tickCount % 10 < 2) mob.getNavigation().moveTo(master, speed);
        }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    /** Fights whoever its master is fighting. */
    private static final class MastersTarget extends Goal {
        private final Mob mob;
        private final boolean playersOnly;

        MastersTarget(Mob mob, boolean playersOnly) {
            this.mob = mob;
            this.playersOnly = playersOnly;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Nullable
        private LivingEntity wanted() {
            LivingEntity master = Minions.masterOf(mob);
            LivingEntity target = master == null || playersOnly && !(master instanceof Player) ? null : Minions.opponentOf(master);
            return target != null && mob.canAttack(target) ? target : null;
        }

        @Override
        public boolean canUse() { return wanted() != null; }

        @Override
        public void tick() {
            LivingEntity wanted = wanted();
            if (wanted != null && wanted != mob.getTarget()) mob.setTarget(wanted);
        }

        @Override
        public void stop() { mob.setTarget(null); }
    }
}
