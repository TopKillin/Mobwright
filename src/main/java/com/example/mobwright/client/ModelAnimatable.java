package com.example.mobwright.client;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.model.ModelLook;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.FlyingAnimal;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The animation state of one mob on screen. Two things play at once:
 * "body" loops idle, walk, swim and so on (or holds death), and "action" plays one-offs such as attack on top of it.
 *
 * Must not keep a reference to the mob: {@link ModelRenderer} relies on mobs being forgotten when they're gone.
 */
final class ModelAnimatable implements GeoReplacedEntity {
    private static final int BLEND_TICKS = 4;
    /** How fast its legs go before it counts as running, and how slow before it's walking again. The most is 1. */
    private static final float RUN = 0.75f;
    private static final float STOP_RUNNING = 0.6f;

    private final ModelAnimations animations;
    private final EntityType<?> type;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this, false);
    private final RandomSource random = RandomSource.create();

    /** What its body is doing, and the animation we picked for that. */
    private String moment = "";
    @Nullable private ModelLook lastLook;
    @Nullable private String loop;
    private boolean running;

    private boolean wasSwinging;
    private int lastHurtTime;
    /** An animation asked for by the server, waiting for the next frame. */
    @Nullable private String requested;
    /** When the things on its body last made particles. */
    private int lastParticleTick = -1;

    ModelAnimatable(ModelAnimations animations, EntityType<?> type) {
        this.animations = animations;
        this.type = type;
    }

    void request(String animation) {
        requested = animation;
    }

    /** True once every other tick. */
    boolean isTimeForParticles(int tick) {
        if (tick == lastParticleTick || tick % 2 != 0) return false;
        lastParticleTick = tick;
        return true;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", BLEND_TICKS, this::body));
        controllers.add(new AnimationController<>(this, "action", 2, this::action));
    }

    private PlayState body(AnimationState<ModelAnimatable> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof LivingEntity mob)) return PlayState.STOP;
        ModelLook look = mob.getData(ModAttachments.MODEL);
        String now = momentOf(mob, state.getLimbSwingAmount());
        while (!knows(look, now) && ModelLook.OTHERWISE.containsKey(now)) now = ModelLook.OTHERWISE.get(now);
        if (!now.equals(moment) || look != lastLook) { // it can change after a reload
            moment = now;
            lastLook = look;
            loop = pick(look, now);
        }
        if (loop == null) return PlayState.STOP;
        RawAnimation animation = RawAnimation.begin();
        return state.setAndContinue(now.equals("death") ? animation.thenPlayAndHold(loop) : animation.thenLoop(loop));
    }

    private String momentOf(LivingEntity mob, float legs) {
        if (mob.deathTime > 0) return "death";
        if (mob.isPassenger()) return "sit";
        if (mob.isInWater() && !mob.onGround()) return "swim";
        if ((mob.isNoGravity() || mob instanceof FlyingMob || mob instanceof FlyingAnimal) && !mob.onGround()) return "fly";
        running = legs > (running ? STOP_RUNNING : RUN);
        return running ? "run" : legs > 0.08f ? "walk" : "idle";
    }

    private PlayState action(AnimationState<ModelAnimatable> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof LivingEntity mob) || mob.deathTime > 0) return PlayState.STOP;
        ModelLook look = mob.getData(ModAttachments.MODEL);
        AnimationController<ModelAnimatable> controller = state.getController();
        boolean busy = controller.getCurrentRawAnimation() != null && !controller.hasAnimationFinished();

        String start = requested == null ? null : pick(look, requested);
        requested = null;
        if (start == null && mob.swinging && !wasSwinging) start = pick(look, "attack");
        // Being hit doesn't interrupt anything else.
        if (start == null && !busy && mob.hurtTime > lastHurtTime) start = pick(look, "hurt");
        wasSwinging = mob.swinging;
        lastHurtTime = mob.hurtTime;

        if (start != null) {
            controller.forceAnimationReset(); // so the same animation can play twice in a row
            return state.setAndContinue(RawAnimation.begin().thenPlay(start));
        }
        return busy ? PlayState.CONTINUE : PlayState.STOP;
    }

    // ------------------------------------------------------------------ which animation

    /** True if the mob's file says what to play then, or if the model has an animation with that name. */
    private boolean knows(ModelLook look, String moment) { return look.animations().containsKey(moment) || animations.find(moment) != null; }

    /** The full name of the animation to play, or null for nothing. */
    @Nullable
    String pick(ModelLook look, String moment) {
        List<String> choices = look.animations().get(moment);
        if (choices == null) return animations.find(moment);
        return choices.isEmpty() ? null : animations.find(choices.get(random.nextInt(choices.size())));
    }

    @Override
    public EntityType<?> getReplacingEntityType() { return type; }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
