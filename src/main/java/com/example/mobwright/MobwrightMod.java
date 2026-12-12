package com.example.mobwright;

import com.example.mobwright.network.PlayAnimationPayload;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Entry point of the mod. NeoForge creates this class once when the game starts.
 *
 * Where things live:
 *  - config/   reading YAML files and describing mistakes in them
 *  - mob/      what a custom mob is, loading them, spawning them, their drops and boss bars
 *  - skill/    WHEN (Trigger), IF (Condition), WHO (Targeter), DO (Actions), and SkillRunner that runs it all
 *  - spawner/  kinds of spawners, where they stand in the world, and making them work
 *  - link/     working together with the MagicSpells mod
 *  - model/    finding Blockbench files
 *  - client/   showing Blockbench models (only used on the player's side)
 *  - command/  /mobwright
 */
@Mod(MobwrightMod.MODID)
public class MobwrightMod {
    public static final String MODID = "mobwright";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** Set by the client side of the mod. Stays empty on a dedicated server, which can't show animations. */
    public static Consumer<PlayAnimationPayload> animationHandler = payload -> {};

    public MobwrightMod(IEventBus modEventBus) {
        ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        modEventBus.addListener(MobwrightMod::registerPayloads);
        copyExamples(folder());
        // Everything else uses @EventBusSubscriber classes, which NeoForge finds automatically.
    }

    /** config/mobwright */
    public static Path folder() {
        return FMLPaths.CONFIGDIR.get().resolve(MODID);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(PlayAnimationPayload.TYPE, PlayAnimationPayload.CODEC,
                (payload, context) -> animationHandler.accept(payload));
    }

    /** First start only: deleting an example keeps it deleted, because the folder still exists. */
    static void copyExamples(Path folder) {
        copyAll(folder.resolve("mobs"), "mobs/examples.yml");
        copyAll(folder.resolve("spawners"), "spawners/examples.yml");
        copyAll(folder.resolve("models"), "models/ember_brute.geo.json", "models/ember_brute.animation.json", "models/ember_brute.png");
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
