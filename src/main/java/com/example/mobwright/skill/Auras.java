package com.example.mobwright.skill;

import com.example.mobwright.MobwrightMod;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/** Things that keep happening to someone for a while. Ends early if that one, or the mob that did it, is gone. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
final class Auras {
    /**
     * @param ticks how long it lasts
     * @param every ticks between two times
     * @param steps what happens each time
     * @param end   what happens when the time is up
     */
    record Kind(int ticks, int every, List<Skill.Step> steps, List<Skill.Step> end) {}

    private static final class Active {
        final SkillContext context;
        final Kind kind;
        final LivingEntity target;
        int age;

        Active(SkillContext context, Kind kind, LivingEntity target) {
            this.context = context;
            this.kind = kind;
            this.target = target;
        }
    }

    private static final List<Active> ACTIVE = new ArrayList<>();

    /** The same aura from the same mob starts over instead of counting double. */
    static void start(SkillContext context, Kind kind, LivingEntity target) {
        ACTIVE.removeIf(each -> each.kind == kind && each.target == target && each.context.user() == context.user());
        ACTIVE.add(new Active(context, kind, target));
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        for (Active each : List.copyOf(ACTIVE)) {
            if (!ACTIVE.contains(each)) continue; // another one started it over in this same tick
            LivingEntity mob = each.context.user();
            boolean gone = mob.isRemoved() || !mob.isAlive() || each.target.isRemoved() || !each.target.isAlive()
                    || each.target.level() != mob.level();
            List<Target> target = List.of(Target.of(each.target));
            if (gone || each.age >= each.kind.ticks()) {
                ACTIVE.remove(each);
                if (!gone) SkillRunner.runSteps(each.context, each.kind.end(), target);
            } else if (each.age++ % each.kind.every() == 0) {
                SkillRunner.runSteps(each.context, each.kind.steps(), target);
            }
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { ACTIVE.clear(); }

    private Auras() {}
}
