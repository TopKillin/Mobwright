package com.example.mobwright.skill;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Mobs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs skills. They never start in the middle of a game event: they wait for the end of the tick, so a skill
 * that kills or pushes something can't upset the hit that caused it.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class SkillRunner {
    /** Skills that set each other off stop after this many links (A hurts B, B's skill hurts A, ...). */
    private static final int MAX_DEPTH = 5;
    /** Shared skills can use each other, but one that keeps using itself has to stop somewhere. */
    private static final int MAX_NESTED = 16;

    private static final class Task {
        int ticksLeft;
        final Runnable work;

        Task(int ticksLeft, Runnable work) {
            this.ticksLeft = ticksLeft;
            this.work = work;
        }
    }

    private static List<Task> tasks = new ArrayList<>();
    /** The skill whose action is running right now, if any. */
    @Nullable private static SkillContext running;
    /** For players and other users of items: the game time at which they can use a skill again. Custom mobs remember it themselves. */
    private static final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    /** Something happened to this mob: queue its skills that were waiting for it. */
    public static void fire(Mob mob, Trigger trigger, @Nullable LivingEntity other) {
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition == null) return;
        for (Skill skill : definition.skills()) {
            if (skill.trigger() == trigger) start(mob, skill, other);
        }
    }

    /** Another mob sent a signal. Only skills waiting for this one go off. */
    public static void signal(Mob mob, String name, LivingEntity sender) {
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition == null) return;
        for (Skill skill : definition.skills()) {
            if (skill.trigger() == Trigger.SIGNAL && name.equals(skill.signal())) start(mob, skill, sender);
        }
    }

    /** Called every tick for every custom mob. */
    public static void tickTimers(Mob mob, MobDefinition definition) {
        for (Skill skill : definition.skills()) {
            if (skill.trigger() == Trigger.TIMER && mob.tickCount % skill.every() == 0) start(mob, skill, null);
        }
    }

    /** True while one of its own skills is acting. Skill damage doesn't count as an attack. */
    public static boolean isActing(LivingEntity user) {
        return running != null && running.user() == user;
    }

    /** Queues one skill. */
    public static void start(LivingEntity user, Skill skill, @Nullable LivingEntity other) {
        int depth = running == null ? 0 : running.depth() + 1;
        if (depth > MAX_DEPTH) return;
        SkillContext context = new SkillContext(user, skill.trigger(), other, depth);
        later(0, () -> begin(context, skill, List.of()));
    }

    /** One skill uses another, from the skills folder. Nothing happens if that isn't there (there was a warning already). */
    static void use(SkillContext context, String id, List<Target> targets) {
        Skill.Shared shared = Mobs.skills().get(id);
        if (shared == null || context.nested() >= MAX_NESTED) return;
        begin(context.deeper(), shared.skill(), targets);
    }

    /** @param given what it affects if the skill doesn't say */
    private static void begin(SkillContext context, Skill skill, List<Target> given) {
        if (!canAct(context)) return;
        MobData data = Mobs.dataOf(context.user()); // only custom mobs have it
        if (context.trigger() != null && cooldownLeft(context.user(), skill) > 0) return;
        if (data != null && skill.once() && data.hasUsed(skill)) return;
        for (Condition condition : skill.conditions()) {
            if (!condition.test(context)) return;
        }
        List<Target> targets = given;
        if (skill.target() != null) {
            targets = skill.target().find(context);
            if (targets.isEmpty()) return; // nobody there: don't waste the cooldown
        }
        if (skill.cooldown() > 0) {
            long readyAt = context.level().getGameTime() + skill.cooldown();
            if (data != null) data.setReadyAt(skill, readyAt);
            else if (context.trigger() != null) cooldowns.computeIfAbsent(context.user().getUUID(), id -> new HashMap<>()).put(skill.key(), readyAt);
        }
        if (data != null && skill.once()) data.setUsed(skill);
        runSteps(context, skill.steps(), targets, 0);
    }

    /** How many ticks until this one can use the skill again. 0 if it can now. */
    public static long cooldownLeft(LivingEntity user, Skill skill) {
        MobData data = Mobs.dataOf(user);
        long readyAt = data != null ? data.readyAt(skill) : cooldowns.getOrDefault(user.getUUID(), Map.of()).getOrDefault(skill.key(), 0L);
        return Math.max(0, readyAt - user.level().getGameTime());
    }

    /** Does these steps once, outside of any skill. NPCs use this when someone picks an answer. */
    public static void run(Mob mob, LivingEntity target, List<Skill.Step> steps) {
        if (steps.isEmpty()) return;
        SkillContext context = new SkillContext(mob, null, target, 0);
        later(0, () -> runSteps(context, steps, List.of(Target.of(target)), 0));
    }

    static void runSteps(SkillContext context, List<Skill.Step> steps, List<Target> targets) { runSteps(context, steps, targets, 0); }

    private static void runSteps(SkillContext context, List<Skill.Step> steps, List<Target> targets, int from) {
        SkillContext before = running;
        running = context;
        try {
            for (int i = from; i < steps.size(); i++) {
                if (!canAct(context)) return;
                Skill.Step step = steps.get(i);
                if (step.action() == null) {
                    if (step.pause() == 0) continue;
                    int next = i + 1;
                    // What's queued now is looked at next tick, so one tick is already covered.
                    later(step.pause() - 1, () -> runSteps(context, steps, targets, next));
                    return;
                }
                List<Target> affected = new ArrayList<>(step.target() == null ? targets : step.target().find(context));
                affected.removeIf(target -> !isThere(context, target.entity()));
                if (!affected.isEmpty()) step.action().runAll(context, affected);
            }
        } catch (RuntimeException e) {
            // One bad skill shouldn't take the whole server down.
            MobwrightMod.LOGGER.error("An action of {} failed", context.user(), e);
        } finally {
            running = before;
        }
    }

    /** Targets may have left or died since the skill started. The mob itself is fine: it may be dying. */
    private static boolean isThere(SkillContext context, @Nullable LivingEntity target) {
        if (target == null || target == context.user()) return true;
        return !target.isRemoved() && target.level() == context.user().level() && target.isAlive();
    }

    /** A dead mob can only finish its death skills. */
    private static boolean canAct(SkillContext context) {
        Entity.RemovalReason gone = context.user().getRemovalReason();
        if (context.trigger() == Trigger.DEATH) return gone == null || gone == Entity.RemovalReason.KILLED;
        return gone == null && context.user().isAlive();
    }

    private static void later(int ticks, Runnable work) {
        tasks.add(new Task(ticks, work));
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 1200 == 0 && !cooldowns.isEmpty()) {
            long now = event.getServer().overworld().getGameTime();
            cooldowns.values().forEach(each -> each.values().removeIf(readyAt -> readyAt <= now));
            cooldowns.values().removeIf(Map::isEmpty);
        }
        if (tasks.isEmpty()) return;
        // Anything queued while these run goes into the new list and waits for the next tick.
        List<Task> current = tasks;
        tasks = new ArrayList<>();
        for (Task task : current) {
            if (task.ticksLeft-- > 0) tasks.add(task);
            else task.work.run();
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        tasks = new ArrayList<>();
        cooldowns.clear();
        running = null;
    }

    private SkillRunner() {}
}
