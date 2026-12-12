package com.example.mobwright.mob;

import com.example.mobwright.ModAttachments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** Mobs that were summoned by another mob or a player, and who that was. */
public final class Minions {
    private static final double RANGE = 64;

    public static void setMaster(Mob minion, LivingEntity master) { minion.setData(ModAttachments.MASTER, master.getUUID()); }

    @Nullable
    private static UUID masterId(Entity mob) {
        return mob.hasData(ModAttachments.MASTER) ? mob.getData(ModAttachments.MASTER) : null;
    }

    /** Null if it has none, or if its master is gone. */
    @Nullable
    public static LivingEntity masterOf(Mob minion) {
        UUID id = masterId(minion);
        if (id == null) return null;
        return ((ServerLevel) minion.level()).getEntity(id) instanceof LivingEntity master && master.isAlive() ? master : null;
    }

    /** The living ones nearby. */
    public static List<Mob> of(LivingEntity master) {
        return master.level().getEntitiesOfClass(Mob.class, master.getBoundingBox().inflate(RANGE),
                mob -> mob.isAlive() && master.getUUID().equals(masterId(mob)));
    }

    /** Whoever this one is fighting: what a mob is chasing, or what a player hit or was hit by a moment ago. */
    @Nullable
    public static LivingEntity opponentOf(LivingEntity fighter) {
        if (fighter instanceof Mob mob) return mob.getTarget();
        if (isRecent(fighter, fighter.getLastHurtMob(), fighter.getLastHurtMobTimestamp())) return fighter.getLastHurtMob();
        return isRecent(fighter, fighter.getLastHurtByMob(), fighter.getLastHurtByMobTimestamp()) ? fighter.getLastHurtByMob() : null;
    }

    private static boolean isRecent(LivingEntity fighter, @Nullable LivingEntity other, int when) {
        return other != null && other.isAlive() && fighter.tickCount - when <= 100;
    }

    /** A master and its minion, or two minions of the same master. */
    public static boolean sameSide(Entity one, Entity other) {
        UUID first = masterId(one);
        UUID second = masterId(other);
        return first != null && (first.equals(other.getUUID()) || first.equals(second)) || second != null && second.equals(one.getUUID());
    }

    private Minions() {}
}
