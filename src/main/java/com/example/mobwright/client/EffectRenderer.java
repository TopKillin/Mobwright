package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.effect.EffectLook;
import com.example.mobwright.model.ModelFiles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Draws the models and items that skills show: the projectiles that have one, and show-model. */
final class EffectRenderer extends EntityRenderer<EffectEntity> {
    /** What a model plays if nobody says what. */
    private static final List<String> USUAL_FLYING = List.of("fly", "idle");
    private static final List<String> USUAL_STANDING = List.of("show", "idle");

    private final ItemRenderer items;
    private final Models models;

    EffectRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.items = context.getItemRenderer();
        this.models = new Models(context);
    }

    @Override
    public void render(EffectEntity effect, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        EffectLook look = effect.look();
        if (look.bright()) light = LightTexture.FULL_BRIGHT;
        pose.pushPose();
        // From here on, z is forward.
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, effect.yRotO, effect.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.rotLerp(partialTick, effect.xRotO, effect.getXRot())));
        float turned = (effect.tickCount + partialTick) * look.spin() / 20 % 360;
        if (turned != 0) {
            pose.mulPose((switch (look.around()) {
                case FORWARD -> Axis.ZP;
                case SIDE -> Axis.XP;
                case UP -> Axis.YP;
            }).rotationDegrees(turned));
        }
        pose.scale(look.scale(), look.scale(), look.scale());
        if (look.model().isEmpty()) drawItem(effect, look, pose, buffers, light);
        else if (ModelRenderer.exists(look.model())) {
            if (effect.playing == null) effect.playing = animation(look, effect.isFlying());
            models.render(effect, 0, partialTick, pose, buffers, light);
        }
        pose.popPose();
    }

    private void drawItem(EffectEntity effect, EffectLook look, PoseStack pose, MultiBufferSource buffers, int light) {
        BakedModel model = items.getModel(look.item(), effect.level(), null, effect.getId());
        if (model.isGui3d()) {
            if (!effect.isFlying()) pose.translate(0, 0.5, 0);
            pose.scale(2, 2, 2); // as an item it's half as big as the real block
        } else if (effect.isFlying()) {
            // Tools and arrows point to the upper right in their picture. That becomes the front.
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.mulPose(Axis.ZP.rotationDegrees(-45));
            pose.mulPose(Axis.YP.rotationDegrees(180));
        } else {
            pose.translate(0, 0.5, 0);
        }
        items.render(look.item(), ItemDisplayContext.FIXED, false, pose, buffers, light, OverlayTexture.NO_OVERLAY, model);
    }

    /** An animation that isn't made to loop holds its last frame, so spikes that came up stay up. */
    @Nullable
    private static RawAnimation animation(EffectLook look, boolean flying) {
        ResourceLocation file = location(ModelFiles.animationPath(look.model()));
        ModelAnimations names = new ModelAnimations(file);
        List<String> wanted = look.animation().isEmpty() ? flying ? USUAL_FLYING : USUAL_STANDING : List.of(look.animation());
        for (String name : wanted) {
            String found = names.find(name);
            if (found == null) continue;
            BakedAnimations animations = GeckoLibCache.getBakedAnimations().get(file);
            boolean loops = flying || animations.getAnimation(found).loopType() == Animation.LoopType.LOOP;
            return loops ? RawAnimation.begin().thenLoop(found) : RawAnimation.begin().thenPlayAndHold(found);
        }
        return null;
    }

    private static ResourceLocation location(String path) { return ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, path); }

    @Override
    public ResourceLocation getTextureLocation(EffectEntity effect) { return InventoryMenu.BLOCK_ATLAS; }

    /** The part that GeckoLib does. One for all models, because the effect itself says which one it is. */
    private static final class Models extends GeoEntityRenderer<EffectEntity> {
        Models(EntityRendererProvider.Context context) {
            super(context, new GeoModel<EffectEntity>() {
                @Override
                public ResourceLocation getModelResource(EffectEntity effect) { return location(ModelFiles.geometryPath(effect.look().model())); }

                @Override
                public ResourceLocation getTextureResource(EffectEntity effect) { return location(ModelFiles.texturePath(effect.look().model())); }

                @Override
                public ResourceLocation getAnimationResource(EffectEntity effect) { return location(ModelFiles.animationPath(effect.look().model())); }

                @Override
                public RenderType getRenderType(EffectEntity effect, ResourceLocation texture) { return RenderType.entityTranslucent(texture); }
            });
        }

        /** Models look towards north in Blockbench, and that has to be the front. */
        @Override
        protected void applyRotations(EffectEntity effect, PoseStack pose, float age, float yaw, float partialTick, float scale) {
            pose.mulPose(Axis.YP.rotationDegrees(180));
            if (!effect.isFlying()) return;
            // Most people draw models standing on the ground, but a shot has to turn around its middle.
            Vec3 middle = middle(GeckoLibCache.getBakedModels().get(getGeoModel().getModelResource(effect)));
            pose.translate(-middle.x, -middle.y, -middle.z);
        }

        private static Vec3 middle(BakedGeoModel model) {
            List<Vector3f> corners = new ArrayList<>();
            model.topLevelBones().forEach(bone -> addCorners(bone, corners));
            if (corners.isEmpty()) return Vec3.ZERO;
            Vector3f low = new Vector3f(corners.getFirst());
            Vector3f high = new Vector3f(low);
            corners.forEach(corner -> {
                low.min(corner);
                high.max(corner);
            });
            return new AABB(new Vec3(low), new Vec3(high)).getCenter();
        }

        private static void addCorners(GeoBone bone, List<Vector3f> corners) {
            for (GeoCube cube : bone.getCubes()) {
                for (GeoQuad quad : cube.quads()) {
                    if (quad == null) continue; // a side without a texture
                    for (GeoVertex vertex : quad.vertices()) corners.add(vertex.position());
                }
            }
            bone.getChildBones().forEach(child -> addCorners(child, corners));
        }
    }
}
