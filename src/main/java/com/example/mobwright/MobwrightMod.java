package com.example.mobwright;

import com.example.mobwright.editor.Editing;
import com.example.mobwright.editor.Manager;
import com.example.mobwright.model.SharedFiles;
import com.example.mobwright.network.AwarenessPayload;
import com.example.mobwright.network.DialogPayloads;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.network.FilePayloads;
import com.example.mobwright.network.PlayAnimationPayload;
import com.example.mobwright.npc.Conversations;
import com.example.mobwright.npc.Disguise;
import com.mojang.logging.LogUtils;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

import java.io.IOException;
import com.example.mobwright.link.ItemwrightLink;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Entry point of the mod. NeoForge creates this class once when the game starts.
 *
 * Where things live:
 *  - config/   reading YAML files and describing mistakes in them
 *  - mob/      what a custom mob is, loading them, spawning them and their boss bars
 *  - item/     telling items apart
 *  - drop/     drop tables, and who gets what from them
 *  - npc/      NPCs: what they are, and talking to them
 *  - editor/   the wand, the manager, and saving changes from the editors. The screens themselves are in client/
 *  - work/     what workers do: their jobs, the task board, and buildings
 *  - skill/    WHEN (Trigger), IF (Condition), WHO (Targeter), DO (Actions), and SkillRunner that runs it all
 *  - faction/  groups that like or hate each other, and the reputation of players
 *  - spawner/  kinds of spawners, where they stand in the world, and making them work
 *  - spawning/ mobs that appear in the world by themselves
 *  - api/      what other mods can use
 *  - link/     working together with the Itemwright and Spellwright mods
 *  - effect/   the models and items that skills show, like a projectile
 *  - model/    finding Blockbench files and skins, how mobs use them, and sending them to players
 *  - client/   showing models and skins, the dialog screen and the NPC editor (only used on the player's side)
 *  - command/  /mobwright
 */
@Mod(MobwrightMod.MODID)
public class MobwrightMod {
    public static final String MODID = "mobwright";
    public static final Logger LOGGER = LogUtils.getLogger();

    /**
     * What to do with messages from the server. Set by the client side of the mod.
     * Stays empty on a dedicated server, which has no screen to show anything on.
     */
    public static Consumer<CustomPacketPayload> clientHandler = payload -> {};

    public MobwrightMod(IEventBus modEventBus) {
        ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        ModComponents.COMPONENTS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        modEventBus.addListener(ModItems::addToCreativeTab);
        ModEntities.ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(ModEntities::addAttributes);
        modEventBus.addListener(MobwrightMod::registerPayloads);
        ItemwrightLink.start();
        copyExamples(folder());
        // Everything else uses @EventBusSubscriber classes, which NeoForge finds automatically.
    }

    /** config/mobwright */
    public static Path folder() {
        return FMLPaths.CONFIGDIR.get().resolve(MODID);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("10");
        registrar.playToClient(PlayAnimationPayload.TYPE, PlayAnimationPayload.CODEC, MobwrightMod::toClient);
        registrar.playToClient(DialogPayloads.Show.TYPE, DialogPayloads.Show.CODEC, MobwrightMod::toClient);
        registrar.playToClient(DialogPayloads.Close.TYPE, DialogPayloads.Close.CODEC, MobwrightMod::toClient);
        registrar.playToClient(AwarenessPayload.TYPE, AwarenessPayload.CODEC, MobwrightMod::toClient);
        registrar.playToClient(EditorPayloads.Open.TYPE, EditorPayloads.Open.CODEC, MobwrightMod::toClient);
        registrar.playToClient(EditorPayloads.Spells.TYPE, EditorPayloads.Spells.CODEC, MobwrightMod::toClient);
        registrar.playToServer(EditorPayloads.AskSpells.TYPE, EditorPayloads.AskSpells.CODEC, (ask, context) ->
                Editing.sendSpells((ServerPlayer) context.player()));
        registrar.playToClient(EditorPayloads.SaveResult.TYPE, EditorPayloads.SaveResult.CODEC, MobwrightMod::toClient);
        registrar.playToClient(FilePayloads.Files.TYPE, FilePayloads.Files.CODEC, MobwrightMod::toClient);
        registrar.playToClient(FilePayloads.Part.TYPE, FilePayloads.Part.CODEC, MobwrightMod::toClient);
        registrar.playToServer(FilePayloads.Request.TYPE, FilePayloads.Request.CODEC, (request, context) ->
                SharedFiles.request((ServerPlayer) context.player(), request));
        registrar.playToServer(DialogPayloads.Answer.TYPE, DialogPayloads.Answer.CODEC, (answer, context) ->
                Conversations.answer((ServerPlayer) context.player(), answer.number(), answer.answer()));
        registrar.playToClient(EditorPayloads.Look.TYPE, EditorPayloads.Look.CODEC, MobwrightMod::toClient);
        registrar.playToServer(EditorPayloads.AskLook.TYPE, EditorPayloads.AskLook.CODEC, (ask, context) ->
                Disguise.sendLook((ServerPlayer) context.player(), ask.mob()));
        registrar.playToServer(EditorPayloads.Save.TYPE, EditorPayloads.Save.CODEC, (save, context) ->
                Editing.save((ServerPlayer) context.player(), save.kind(), save.id(), save.yaml()));
        registrar.playToClient(EditorPayloads.Manager.TYPE, EditorPayloads.Manager.CODEC, MobwrightMod::toClient);
        registrar.playToClient(EditorPayloads.OfferNew.TYPE, EditorPayloads.OfferNew.CODEC, MobwrightMod::toClient);
        registrar.playToServer(EditorPayloads.Act.TYPE, EditorPayloads.Act.CODEC, (act, context) ->
                Manager.act((ServerPlayer) context.player(), act));
    }

    private static void toClient(CustomPacketPayload payload, IPayloadContext context) {
        clientHandler.accept(payload);
    }

    /** First start only: deleting an example keeps it deleted, because the folder still exists. */
    static void copyExamples(Path folder) {
        copyAll(folder.resolve("mobs"), "mobs/examples.yml");
        copyAll(folder.resolve("drops"), "drops/examples.yml");
        copyAll(folder.resolve("natural-spawns"), "natural-spawns/examples.yml");
        copyAll(folder.resolve("spawners"), "spawners/examples.yml");
        copyAll(folder.resolve("skills"), "skills/examples.yml");
        copyAll(folder.resolve("factions"), "factions/examples.yml");
        copyAll(folder.resolve("npcs"), "npcs/old_tom.yml", "npcs/village.yml", "npcs/workers.yml");
        copyAll(folder.resolve("buildings"), "buildings/cottage.nbt");
        copyAll(folder.resolve("skins"), "skins/old_tom.png");
        copyAll(folder.resolve("models"), "models/ember_brute.geo.json", "models/ember_brute.animation.json", "models/ember_brute.png");
        // A folder of their own, so people who already had the mod get them too.
        copyAll(folder.resolve("models/effects"), "effects/ember_orb.geo.json", "effects/ember_orb.animation.json", "effects/ember_orb.png",
                "effects/ice_spikes.geo.json", "effects/ice_spikes.animation.json", "effects/ice_spikes.png");
    }

    private static void copyAll(Path target, String... examples) {
        if (Files.exists(target)) return;
        try {
            Files.createDirectories(target);
            for (String example : examples) {
                try (InputStream in = MobwrightMod.class.getResourceAsStream("/examples/" + example)) {
                    if (in == null) throw new IOException("missing from the mod: " + example);
                    Files.copy(in, target.resolve(example.substring(example.indexOf('/') + 1)));
                }
            }
        } catch (IOException e) {
            LOGGER.error("Couldn't create the example files in {}", target, e);
        }
    }
}
