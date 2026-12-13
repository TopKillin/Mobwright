package com.example.mobwright.client;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.model.ModelLook;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Draws what a mob holds and wears on the bones of its model, and lets particles come from them. */
final class AttachedLayer extends GeoRenderLayer<ModelAnimatable> {
    private final ModelRenderer renderer;

    AttachedLayer(ModelRenderer renderer) {
        super(renderer);
        this.renderer = renderer;
    }

    @Override
    public void renderForBone(PoseStack pose, ModelAnimatable animatable, GeoBone bone, RenderType type, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        LivingEntity mob = renderer.getCurrentEntity();
        if (mob == null) return;
        for (ModelLook.Attached attached : mob.getData(ModAttachments.MODEL).attached()) {
            if (!attached.bone().equals(bone.getName())) continue;
            ItemStack stack = attached.stack(mob);
            if (stack.isEmpty() && attached.particle().isEmpty()) continue;
            pose.pushPose();
            // The bone's own turn is already in there.
            RenderUtil.translateToPivotPoint(pose, bone);
            Vec3 move = attached.move();
            pose.translate(move.x / 16, move.y / 16, -move.z / 16);
            if (stack.isEmpty()) makeParticle(pose, mob, attached);
            else drawItem(pose, mob, attached, stack, buffers, light);
            pose.popPose();
        }
    }

    private static void drawItem(PoseStack pose, LivingEntity mob, ModelLook.Attached attached, ItemStack stack, MultiBufferSource buffers, int light) {
        Vec3 rotate = attached.rotate();
        pose.mulPose(Axis.YP.rotationDegrees((float) rotate.y));
        pose.mulPose(Axis.XP.rotationDegrees((float) rotate.x));
        pose.mulPose(Axis.ZP.rotationDegrees((float) rotate.z));
        float scale = (float) attached.scale();
        pose.scale(scale, scale, scale);
        boolean left = attached.bone().contains("left");
        ItemDisplayContext context = ItemDisplayContext.FIXED;
        if (attached.bone().contains("hand") || attached.slot().contains("hand")) {
            // Held items lie along the arm, like a player holds them.
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        } else if (attached.slot().equals("head")) {
            context = ItemDisplayContext.HEAD;
            // The size and height that the game gives hats on normal mobs.
            pose.translate(0, 0.25f, 0);
            pose.scale(0.625f, 0.625f, 0.625f);
        }
        Minecraft.getInstance().getItemRenderer().renderStatic(mob, stack, context, left, pose, buffers, mob.level(), light,
                OverlayTexture.NO_OVERLAY, mob.getId());
    }

    private void makeParticle(PoseStack pose, LivingEntity mob, ModelLook.Attached attached) {
        Minecraft minecraft = Minecraft.getInstance();
        // Not for the mob in the NPC editor, which isn't in the world.
        if (minecraft.isPaused() || minecraft.level == null || minecraft.level.getEntity(mob.getId()) != mob || !renderer.isTimeForParticles()) return;
        Vector3f spot = pose.last().pose().transformPosition(new Vector3f());
        Vec3 where = minecraft.gameRenderer.getMainCamera().getPosition().add(spot.x, spot.y, spot.z);
        minecraft.level.addParticle(attached.particle().orElseThrow(), where.x, where.y, where.z, 0, 0, 0);
    }
}
