package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.npc.NpcEntity;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.function.Consumer;

/** Draws NPCs that wear a player skin. Those with a Blockbench model are drawn by {@link ModelRenderer} instead. */
final class NpcRenderer extends MobRenderer<NpcEntity, PlayerModel<NpcEntity>> {
    private static final ResourceLocation WIDE_SKIN = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final ResourceLocation SLIM_SKIN = ResourceLocation.withDefaultNamespace("textures/entity/player/slim/alex.png");
    private static final double LINE_HEIGHT = 0.26;

    private final PlayerModel<NpcEntity> wide;
    private final PlayerModel<NpcEntity> slim;

    NpcRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = model;
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
        addLayer(new CustomHeadLayer<>(this, context.getModelSet(), context.getItemInHandRenderer()));
    }

    @Override
    public void render(NpcEntity npc, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (StandIns.render(npc, yaw, partialTick, pose, buffers, light)) {
            if (shouldShowName(npc)) renderNameTag(npc, npc.getDisplayName(), pose, buffers, light, partialTick);
            return;
        }
        PlayerSkin borrowed = playerSkin(npc);
        model = (borrowed == null ? npc.isSlim() : borrowed.model() == PlayerSkin.Model.SLIM) ? slim : wide;
        model.rightArmPose = npc.getMainHandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        if (npc.isAggressive() && npc.getMainHandItem().getItem() instanceof BowItem) model.rightArmPose = HumanoidModel.ArmPose.BOW_AND_ARROW;
        model.leftArmPose = npc.getOffhandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        super.render(npc, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(NpcEntity npc) {
        PlayerSkin borrowed = playerSkin(npc);
        if (borrowed != null) return borrowed.texture();
        if (!npc.skin().isEmpty()) {
            ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, SkinFiles.path(npc.skin()));
            // Without the file it would be covered in purple and black squares.
            if (Minecraft.getInstance().getResourceManager().getResource(texture).isPresent()) return texture;
        }
        return npc.isSlim() ? SLIM_SKIN : WIDE_SKIN;
    }

    /** The skin of a real player. Null if the NPC doesn't use one, or while the game is still looking it up. */
    @Nullable
    private static PlayerSkin playerSkin(NpcEntity npc) {
        if (npc.playerSkin().isEmpty()) return null;
        // The game remembers the answers of both, so asking again for every frame is fine.
        Optional<GameProfile> profile = SkullBlockEntity.fetchGameProfile(npc.playerSkin()).getNow(Optional.empty());
        return profile.map(found -> Minecraft.getInstance().getSkinManager().getInsecureSkin(found)).orElse(null);
    }

    /** Real players are drawn a bit smaller than their model as well. */
    @Override
    protected void scale(NpcEntity npc, PoseStack pose, float partialTick) {
        pose.scale(0.9375f, 0.9375f, 0.9375f);
    }

    @Override
    protected void renderNameTag(NpcEntity npc, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        twoLines(npc, pose, name, line -> super.renderNameTag(npc, line, pose, buffers, light, partialTick));
    }

    /** Draws an NPC's title where the name normally is, and the name above it. */
    static void twoLines(LivingEntity mob, PoseStack pose, Component name, Consumer<Component> drawer) {
        boolean hasTitle = mob instanceof NpcEntity npc && !npc.title().getString().isEmpty();
        pose.pushPose();
        if (hasTitle) {
            drawer.accept(((NpcEntity) mob).title());
            pose.translate(0, LINE_HEIGHT, 0);
        }
        drawer.accept(name);
        pose.popPose();
    }
}
