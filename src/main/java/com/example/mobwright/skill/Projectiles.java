package com.example.mobwright.skill;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.effect.EffectLook;
import com.example.mobwright.model.Bones;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shots. They aren't real entities, just spots that fly along and look for something to hit.
 * What you see is a trail of particles, or a model that's moved along with the spot.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
final class Projectiles {
    /**
     * @param particle the trail, or null for none
     * @param look    the model or item that flies, or null for only the trail
     * @param speed   blocks per tick
     * @param size    how close it has to get to hit
     * @param gravity how much faster it falls every tick, in blocks per tick
     * @param homing  from 0 (straight ahead) to 1 (turns right away)
     * @param pierce  flies on after hitting someone
     * @param bone    the part of the body it comes from, or null for the eyes
     * @param hit     what it does to whoever it hits
     * @param end     what happens where it stops
     */
    record Kind(@Nullable ParticleOptions particle, @Nullable EffectLook look, double speed, double range, double size, double gravity, double homing,
                boolean pierce, @Nullable String bone, List<Skill.Step> hit, List<Skill.Step> end) {}

    private static final class Shot {
        final SkillContext context;
        final Kind kind;
        @Nullable final LivingEntity prey;
        final Set<LivingEntity> alreadyHit = new HashSet<>();
        Vec3 position;
        Vec3 motion;
        double flown;
        @Nullable EffectEntity effect;

        Shot(SkillContext context, Kind kind, @Nullable LivingEntity prey, Vec3 position, Vec3 motion) {
            this.context = context;
            this.kind = kind;
            this.prey = prey;
            this.position = position;
            this.motion = motion;
        }
    }

    private static final List<Shot> FLYING = new ArrayList<>();

    /** @param spread the angle between two of them, in degrees */
    static void shoot(SkillContext context, Kind kind, Target target, int amount, double spread) {
        boolean atSelf = target.entity() == context.user(); // then it flies where the user looks
        Vec3 from = kind.bone() == null ? context.user().getEyePosition().subtract(0, 0.2, 0) : Bones.position(context.user(), kind.bone());
        Vec3 aim = atSelf ? context.user().getLookAngle() : target.middle().subtract(from);
        if (aim.lengthSqr() < 1e-6) aim = context.user().getLookAngle();
        for (int i = 0; i < amount; i++) {
            float turn = (float) ((i - (amount - 1) / 2.0) * spread * Mth.DEG_TO_RAD);
            Shot shot = new Shot(context, kind, atSelf ? null : target.entity(), from, aim.normalize().yRot(turn).scale(kind.speed()));
            if (kind.look() != null) shot.effect = EffectEntity.launch(context.level(), kind.look(), from, shot.motion);
            FLYING.add(shot);
        }
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (FLYING.isEmpty()) return;
        // A copy, because a hit may shoot new ones.
        for (Shot shot : List.copyOf(FLYING)) {
            if (!fly(shot)) FLYING.remove(shot);
        }
    }

    /** Returns false when it's over. */
    private static boolean fly(Shot shot) {
        LivingEntity shooter = shot.context.user();
        if (shooter.isRemoved() || !shooter.isAlive()) return false;
        ServerLevel level = shot.context.level();
        Kind kind = shot.kind;
        if (kind.homing() > 0 && shot.prey != null && shot.prey.isAlive() && shot.prey.level() == level) {
            Vec3 wanted = shot.prey.getBoundingBox().getCenter().subtract(shot.position).normalize().scale(kind.speed());
            shot.motion = shot.motion.lerp(wanted, kind.homing());
        }
        shot.motion = shot.motion.add(0, -kind.gravity(), 0);
        Vec3 from = shot.position;
        Vec3 ahead = from.add(shot.motion);
        if (!level.isLoaded(BlockPos.containing(ahead))) return false;
        HitResult wall = level.clip(new ClipContext(from, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        boolean blocked = wall.getType() != HitResult.Type.MISS;
        Vec3 to = blocked ? wall.getLocation() : ahead;

        // The nearest first, so it doesn't hit someone who stands behind another.
        List<LivingEntity> inTheWay = level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(kind.size() + 1),
                other -> other != shooter && other.isAlive() && !other.isSpectator() && !shot.alreadyHit.contains(other)
                        && !Targeter.isOnSameSide(shot.context.user(), other) && touches(other, from, to, kind.size()));
        inTheWay.sort(Comparator.comparingDouble(other -> other.distanceToSqr(from)));
        for (LivingEntity other : inTheWay) {
            shot.alreadyHit.add(other);
            Vec3 where = other.getBoundingBox().getCenter();
            SkillRunner.runSteps(shot.context, kind.hit(), List.of(Target.of(other)));
            if (!kind.pierce()) {
                if (shot.effect != null) shot.effect.fly(where, shot.motion);
                SkillRunner.runSteps(shot.context, kind.end(), List.of(Target.at(where)));
                return false;
            }
        }

        double length = to.distanceTo(from);
        if (shot.effect != null) shot.effect.fly(to, shot.motion);
        int dots = kind.particle() == null ? 0 : Math.max(1, (int) Math.ceil(length / 0.4));
        for (int i = 1; i <= dots; i++) {
            Vec3 dot = from.lerp(to, (double) i / dots);
            level.sendParticles(kind.particle(), dot.x, dot.y, dot.z, 1, 0.03, 0.03, 0.03, 0);
        }
        shot.position = to;
        shot.flown += length;
        if (!blocked && shot.flown < kind.range()) return true;
        // A bit in front of the wall, so things that appear there aren't stuck in it.
        Vec3 stop = blocked ? to.subtract(shot.motion.normalize().scale(0.1)) : to;
        SkillRunner.runSteps(shot.context, kind.end(), List.of(Target.at(stop)));
        return false;
    }

    private static boolean touches(LivingEntity other, Vec3 from, Vec3 to, double size) {
        AABB box = other.getBoundingBox().inflate(size);
        return box.contains(from) || box.clip(from, to).isPresent();
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { FLYING.clear(); }

    private Projectiles() {}
}
