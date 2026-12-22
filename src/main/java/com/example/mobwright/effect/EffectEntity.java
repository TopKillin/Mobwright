package com.example.mobwright.effect;

import com.example.mobwright.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

/**
 * A model that a skill shows. It's only there to look at: nothing can touch it, and it isn't saved with the world.
 * It goes away by itself, so a skill that's cut short can't leave one behind.
 */
public final class EffectEntity extends Entity implements GeoEntity {
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> ANIMATION = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SPIN = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> AROUND = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> BRIGHT = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(EffectEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    /** Which animation of its model to play. Only the player's side knows that, so the renderer fills it in. Null for none. */
    @Nullable public RawAnimation playing;

    /** How many ticks are left. */
    private int life = 2;
    @Nullable private LivingEntity follows;
    private double height;
    /** Where the server says it is now. */
    @Nullable private Vec3 heading;
    private float headingYaw;
    private float headingPitch;

    public EffectEntity(EntityType<? extends EffectEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true; // the model can be much bigger than its box
    }

    private static EffectEntity create(ServerLevel level, EffectLook look, Vec3 position, float yaw, float pitch, int ticks, boolean flying) {
        EffectEntity effect = new EffectEntity(ModEntities.EFFECT.get(), level);
        effect.entityData.set(MODEL, look.model());
        effect.entityData.set(ANIMATION, look.animation());
        effect.entityData.set(ITEM, look.item().copy());
        effect.entityData.set(SCALE, look.scale());
        effect.entityData.set(SPIN, look.spin());
        effect.entityData.set(AROUND, look.around().ordinal());
        effect.entityData.set(BRIGHT, look.bright());
        effect.entityData.set(FLYING, flying);
        effect.life = ticks;
        effect.moveTo(position.x, position.y, position.z, yaw, pitch);
        return effect;
    }

    /** One that stays in a place for a while, or with someone. */
    public static void show(ServerLevel level, EffectLook look, Vec3 position, float yaw, int ticks, @Nullable LivingEntity follows, double height) {
        EffectEntity effect = create(level, look, position.add(0, height, 0), yaw, 0, ticks, false);
        effect.follows = follows;
        effect.height = height;
        level.addFreshEntity(effect);
    }

    /** One that flies. Whoever made it has to call {@link #fly} every tick. */
    public static EffectEntity launch(ServerLevel level, EffectLook look, Vec3 position, Vec3 motion) {
        EffectEntity effect = create(level, look, position, yawOf(motion), pitchOf(motion), 2, true);
        level.addFreshEntity(effect);
        return effect;
    }

    /** Moves it, and keeps it for one more tick. */
    public void fly(Vec3 position, Vec3 motion) {
        moveTo(position.x, position.y, position.z, yawOf(motion), pitchOf(motion));
        life = 2;
    }

    private static float yawOf(Vec3 way) { return (float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG); }
    private static float pitchOf(Vec3 way) { return (float) (-Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG); }

    public EffectLook look() {
        return new EffectLook(entityData.get(MODEL), entityData.get(ANIMATION), entityData.get(ITEM), entityData.get(SCALE), entityData.get(SPIN),
                EffectLook.Around.values()[Mth.clamp(entityData.get(AROUND), 0, 2)], entityData.get(BRIGHT));
    }

    public boolean isFlying() { return entityData.get(FLYING); }

    /** Nothing from super: it doesn't fall, burn or get wet. */
    @Override
    public void tick() {
        if (level().isClientSide) {
            if (heading != null) {
                setPos(heading);
                setRot(headingYaw, headingPitch);
                heading = null;
            }
            return;
        }
        if (follows != null) {
            if (follows.isRemoved() || !follows.isAlive() || follows.level() != level()) {
                discard();
                return;
            }
            setPos(follows.getX(), follows.getY() + height, follows.getZ());
        }
        if (--life < 0) discard();
    }

    /** Waits for the next tick, so the game draws everything between the old and the new place. */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        heading = new Vec3(x, y, z);
        headingYaw = yaw;
        headingPitch = pitch;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(MODEL, "").define(ANIMATION, "").define(ITEM, ItemStack.EMPTY).define(SCALE, 1f).define(SPIN, 0f)
                .define(AROUND, 0).define(BRIGHT, false).define(FLYING, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "effect", 0, state -> playing == null ? PlayState.STOP : state.setAndContinue(playing)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
