package com.example.mobwright.mob;

import com.example.mobwright.MobwrightMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Remembers who did how much damage to every custom mob. Mobs with "threat: true" attack whoever did the most.
 * Skills can use it too ("top-threat") and add to it, for example to make the mob go for someone.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class Threat {
    /** Someone else has to be this much more of a threat before the mob changes its mind. */
    private static final double SWITCH_AT = 1.1;

    private static final Map<Mob, Map<UUID, Double>> TABLES = new WeakHashMap<>();

    /** A negative amount makes the mob care less. */
    public static void add(Mob mob, LivingEntity attacker, double amount) {
        if (attacker == mob) return;
        Map<UUID, Double> table = TABLES.computeIfAbsent(mob, key -> new HashMap<>());
        if (table.merge(attacker.getUUID(), amount, Double::sum) <= 0) table.remove(attacker.getUUID());
    }

    private static double of(Mob mob, LivingEntity attacker) {
        return TABLES.getOrDefault(mob, Map.of()).getOrDefault(attacker.getUUID(), 0.0);
    }

    /** Everyone who hurt it and is still around, the biggest threat first. */
    public static List<LivingEntity> everyone(Mob mob) {
        Map<UUID, Double> table = TABLES.get(mob);
        if (table == null || table.isEmpty()) return List.of();
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE) * 1.5; // farther away, and it forgets you
        List<LivingEntity> found = new ArrayList<>();
        table.keySet().removeIf(id -> {
            if (!(((ServerLevel) mob.level()).getEntity(id) instanceof LivingEntity other)) return true;
            if (!mob.canAttack(other) || other.distanceToSqr(mob) > range * range) return true;
            found.add(other);
            return false;
        });
        found.sort((one, other) -> Double.compare(of(mob, other), of(mob, one)));
        return found;
    }

    @Nullable
    public static LivingEntity top(Mob mob) {
        List<LivingEntity> everyone = everyone(mob);
        return everyone.isEmpty() ? null : everyone.getFirst();
    }

    @SubscribeEvent
    static void onDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide && Mobs.dataOf(mob) != null
                && event.getSource().getEntity() instanceof LivingEntity attacker) {
            float damage = HealthLoss.from(event);
            if (damage > 0) add(mob, attacker, damage);
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { TABLES.clear(); }

    /** Makes the mob fight the biggest threat. */
    static final class TargetGoal extends Goal {
        private final Mob mob;

        TargetGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() { return top(mob) != null; }

        @Override
        public void tick() {
            LivingEntity top = top(mob);
            LivingEntity current = mob.getTarget();
            if (top == null || top == current) return;
            if (current == null || !mob.canAttack(current) || of(mob, top) > of(mob, current) * SWITCH_AT) mob.setTarget(top);
        }

        @Override
        public void stop() { mob.setTarget(null); }
    }

    private Threat() {}
}
