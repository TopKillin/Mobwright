package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.model.ModelFiles;
import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

import java.util.concurrent.ConcurrentMap;

/** Draws mobs with one particular Blockbench model. There is one of these for each model in use. */
final class ModelRenderer extends GeoReplacedEntityRenderer<LivingEntity, ModelAnimatable> {
    private final ModelAnimations animations;
    /** weakKeys: an entry disappears by itself once the mob is gone. It also tells apart mobs that reuse an id. */
    private final ConcurrentMap<LivingEntity, ModelAnimatable> animatables = new MapMaker().weakKeys().makeMap();
    private boolean timeForParticles;

    ModelRenderer(EntityRendererProvider.Context context, String model) {
        super(context, new Model(model), null);
        this.animations = new ModelAnimations(location(ModelFiles.animationPath(model)));
        addRenderLayer(new AttachedLayer(this));
    }

    /** Whether the mob we're drawing now should make particles. All of them at once, so this is found out only once per mob. */
    boolean isTimeForParticles() { return timeForParticles; }

    static boolean exists(String model) {
        return GeckoLibCache.getBakedModels().containsKey(location(ModelFiles.geometryPath(model)));
    }

    private static ResourceLocation location(String path) {
        return ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, path);
    }

    ModelAnimatable animatableOf(LivingEntity mob) {
        return animatables.computeIfAbsent(mob, key -> new ModelAnimatable(animations, key.getType()));
    }

    @Override
    public void render(LivingEntity mob, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        this.currentEntity = mob;
        this.timeForParticles = animatableOf(mob).isTimeForParticles(mob.tickCount);
        defaultRender(pose, animatableOf(mob), buffers, null, null, yaw, partialTick, light);
    }

    @Override
    public ModelAnimatable getAnimatable() {
        return currentEntity == null ? null : animatableOf(currentEntity);
    }

    @Override
    public ResourceLocation getTextureLocation(LivingEntity mob) {
        return getGeoModel().getTextureResource(animatableOf(mob), this);
    }

    /** NPCs can have a second line under their name. */
    @Override
    protected void renderNameTag(LivingEntity mob, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        NpcRenderer.twoLines(mob, pose, name, line -> super.renderNameTag(mob, line, pose, buffers, light, partialTick));
    }

    /** With its own death animation, the model shouldn't also tip over sideways. */
    @Override
    protected float getDeathMaxRotation(ModelAnimatable animatable) {
        return animatable.pick(currentEntity.getData(ModAttachments.MODEL), "death") != null ? 0 : 90;
    }

    /** Tells GeckoLib which files belong to the model, and turns the bone called "head" to where the mob looks. */
    private static final class Model extends GeoModel<ModelAnimatable> {
        private final ResourceLocation geometry;
        private final ResourceLocation texture;
        private final ResourceLocation animation;

        Model(String name) {
            this.geometry = location(ModelFiles.geometryPath(name));
            this.texture = location(ModelFiles.texturePath(name));
            this.animation = location(ModelFiles.animationPath(name));
        }

        @Override
        public ResourceLocation getModelResource(ModelAnimatable animatable) { return geometry; }

        @Override
        public ResourceLocation getTextureResource(ModelAnimatable animatable) { return texture; }

        @Override
        public ResourceLocation getAnimationResource(ModelAnimatable animatable) { return animation; }

        @Override
        public void setCustomAnimations(ModelAnimatable animatable, long id, AnimationState<ModelAnimatable> state) {
            GeoBone head = getAnimationProcessor().getBone("head");
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            boolean dying = state.getData(DataTickets.ENTITY) instanceof LivingEntity mob && mob.deathTime > 0;
            if (head == null || data == null || dying) return;
            head.setRotX(data.headPitch() * Mth.DEG_TO_RAD);
            head.setRotY(data.netHeadYaw() * Mth.DEG_TO_RAD);
        }
    }
}
