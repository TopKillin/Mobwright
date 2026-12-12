package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.network.PlayAnimationPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The player's side of the mod: shows custom mobs with their Blockbench model.
 *
 * The mob itself stays a normal zombie, wolf or whatever its base is, so it keeps that mob's behaviour.
 * Only at the moment it would be drawn do we step in and draw the model instead.
 */
@Mod(value = MobwrightMod.MODID, dist = Dist.CLIENT)
public final class MobwrightClient {
    @Nullable private EntityRendererProvider.Context context;
    private final Map<String, ModelRenderer> renderers = new HashMap<>();
    private final Set<String> reportedMissing = new HashSet<>();

    public MobwrightClient(IEventBus modEventBus) {
        modEventBus.addListener(this::addModelFolder);
        modEventBus.addListener(this::onRenderersReady);
        NeoForge.EVENT_BUS.addListener(this::onRender);
        MobwrightMod.animationHandler = this::playAnimation;
    }

    private void addModelFolder(AddPackFindersEvent event) {
        if (event.getPackType() == PackType.CLIENT_RESOURCES) {
            event.addRepositorySource(packs -> packs.accept(ModelFolderPack.create()));
        }
    }

    /** Happens at startup and after every resource reload, so changed models are picked up. */
    private void onRenderersReady(EntityRenderersEvent.AddLayers event) {
        context = event.getContext();
        renderers.clear();
        reportedMissing.clear();
    }

    @SuppressWarnings("rawtypes")
    private void onRender(RenderLivingEvent.Pre event) {
        ModelRenderer renderer = rendererFor(event.getEntity());
        if (renderer == null) return;
        event.setCanceled(true);
        LivingEntity mob = event.getEntity();
        renderer.render(mob, mob.getViewYRot(event.getPartialTick()), event.getPartialTick(),
                event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
    }

    private void playAnimation(PlayAnimationPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.getEntity(payload.entityId()) instanceof LivingEntity mob) {
            ModelRenderer renderer = rendererFor(mob);
            if (renderer != null) renderer.animatableOf(mob).request(payload.animation());
        }
    }

    /** Null if this mob should look like it normally does. */
    @Nullable
    private ModelRenderer rendererFor(LivingEntity mob) {
        if (context == null || !mob.hasData(ModAttachments.MODEL)) return null;
        String model = mob.getData(ModAttachments.MODEL);
        if (model.isEmpty()) return null;
        if (!ModelRenderer.exists(model)) {
            if (reportedMissing.add(model)) {
                MobwrightMod.LOGGER.warn("Can't show model '{}': {}.geo.json isn't in config/mobwright/models, or has a mistake in it",
                        model, model);
            }
            return null;
        }
        return renderers.computeIfAbsent(model, name -> new ModelRenderer(context, name));
    }
}
