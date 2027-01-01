package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.ModEntities;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.network.AwarenessPayload;
import com.example.mobwright.network.DialogPayloads;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.network.FilePayloads;
import com.example.mobwright.network.PlayAnimationPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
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
 * The player's side of the mod: shows Blockbench models and NPCs, and opens their screens.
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
        NeoForge.EVENT_BUS.addListener(AwarenessMarks::render);
        NeoForge.EVENT_BUS.addListener(SpellForge::tick);
        modEventBus.addListener(MobwrightClient::addRenderers);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            ClientFiles.leave();
            LookPreviews.clear();
            AwarenessMarks.clear();
            SpellForge.clear();
        });
        MobwrightMod.clientHandler = this::receive;
        ClientFiles.start(this::forgetModels);
    }

    private static void addRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.NPC.get(), NpcRenderer::new);
        event.registerEntityRenderer(ModEntities.EFFECT.get(), EffectRenderer::new);
    }

    private void receive(CustomPacketPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        switch (payload) {
            case PlayAnimationPayload animation -> playAnimation(animation);
            case AwarenessPayload awareness -> AwarenessMarks.receive(awareness);
            case FilePayloads.Files files -> ClientFiles.receive(files);
            case FilePayloads.Part part -> ClientFiles.receive(part);
            case DialogPayloads.Show page -> {
                if (minecraft.screen instanceof DialogScreen screen) screen.show(page);
                else minecraft.setScreen(new DialogScreen(page));
            }
            case DialogPayloads.Close close -> {
                if (minecraft.screen instanceof DialogScreen screen && screen.isShowing(close.number())) minecraft.setScreen(null);
            }
            case EditorPayloads.Open open -> {
                if (minecraft.level == null) return;
                SpellForge.spells = open.spells();
                NeedsScreen.classes = open.classes();
                NeedsScreen.jobs = open.jobs();
                ManagerScreen back = managerBehind(minecraft.screen);
                minecraft.setScreen(open.kind() == EntryKind.MOB ? new MobEditorScreen(open, minecraft.level, back)
                        : new NpcEditorScreen(open, minecraft.level, back));
            }
            case EditorPayloads.Spells spells -> SpellForge.receive(spells);
            case EditorPayloads.Look look -> LookPreviews.receive(look);
            case EditorPayloads.SaveResult result -> {
                if (minecraft.screen instanceof EditorScreen<?> screen) screen.onResult(result);
            }
            case EditorPayloads.Manager manager -> {
                ManagerScreen open = managerBehind(minecraft.screen);
                if (open != null) open.update(manager);
                else if (manager.open() && minecraft.level != null) minecraft.setScreen(new ManagerScreen(manager, minecraft.level));
                if (minecraft.screen instanceof NewEntryScreen screen && !manager.good()) screen.problem(manager.message());
            }
            case EditorPayloads.OfferNew offer -> minecraft.setScreen(NewEntryScreen.create(null, EntryKind.MOB, offer.base()));
            default -> MobwrightMod.LOGGER.warn("Unexpected message {}", payload.type());
        }
    }

    /** The manager that's open, or that comes back when the screen on top of it closes. */
    @Nullable
    private static ManagerScreen managerBehind(@Nullable Screen screen) {
        return switch (screen) {
            case ManagerScreen manager -> manager;
            case NewEntryScreen entry -> entry.manager();
            case null, default -> null;
        };
    }

    private void addModelFolder(AddPackFindersEvent event) {
        if (event.getPackType() == PackType.CLIENT_RESOURCES) {
            event.addRepositorySource(packs -> packs.accept(ModelFolderPack.create()));
        }
    }

    /** Happens at startup and after every resource reload, so changed models are picked up. */
    private void onRenderersReady(EntityRenderersEvent.AddLayers event) {
        context = event.getContext();
        forgetModels();
    }

    private void forgetModels() {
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
        String model = mob.getData(ModAttachments.MODEL).model();
        if (model.isEmpty()) return null;
        if (!ModelRenderer.exists(model)) {
            if (reportedMissing.add(model)) {
                MobwrightMod.LOGGER.warn("Can't show model '{}': {}.geo.json isn't there, or has a mistake in it",
                        model, model);
            }
            return null;
        }
        return renderers.computeIfAbsent(model, name -> new ModelRenderer(context, name));
    }
}
