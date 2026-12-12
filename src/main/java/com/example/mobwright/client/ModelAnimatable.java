package com.example.mobwright.client;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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

/**
 * The animation state of one mob on screen. Two things play at once:
 * "body" loops idle or walk (or holds death), and "action" plays one-offs such as attack on top of it.
 *
 * Must not keep a reference to the mob: {@link ModelRenderer} relies on mobs being forgotten when they're gone.
 */
final class ModelAnimatable implements GeoReplacedEntity {
    private static final int BLEND_TICKS = 4;

    private final ModelAnimations animations;
    private final EntityType<?> type;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this, false);

    private boolean wasSwinging;
    /** An animation asked for by a skill, waiting for the next frame. */
    @Nullable private String requested;

    ModelAnimatable(ModelAnimations animations, EntityType<?> type) {
        this.animations = animations;
        this.type = type;
    }

    void request(String animation) {
        requested = animation;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", BLEND_TICKS, this::body));
        controllers.add(new AnimationController<>(this, "action", 2, this::action));
    }

    private PlayState body(AnimationState<ModelAnimatable> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof LivingEntity mob)) return PlayState.STOP;
        if (mob.deathTime > 0) {
            String death = animations.find("death");
            return death == null ? PlayState.STOP : state.setAndContinue(RawAnimation.begin().thenPlayAndHold(death));
        }
        String walk = state.getLimbSwingAmount() > 0.08f ? animations.find("walk") : null;
        String loop = walk != null ? walk : animations.find("idle");
        return loop == null ? PlayState.STOP : state.setAndContinue(RawAnimation.begin().thenLoop(loop));
    }

    private PlayState action(AnimationState<ModelAnimatable> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof LivingEntity mob) || mob.deathTime > 0) return PlayState.STOP;
        String start = requested == null ? null : animations.find(requested);
        requested = null;
        if (start == null && mob.swinging && !wasSwinging) start = animations.find("attack");
        wasSwinging = mob.swinging;

        AnimationController<ModelAnimatable> controller = state.getController();
        if (start != null) {
            controller.forceAnimationReset(); // so the same animation can play twice in a row
            return state.setAndContinue(RawAnimation.begin().thenPlay(start));
        }
        return controller.getCurrentRawAnimation() == null || controller.hasAnimationFinished() ? PlayState.STOP : PlayState.CONTINUE;
    }

    @Override
    public EntityType<?> getReplacingEntityType() { return type; }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
