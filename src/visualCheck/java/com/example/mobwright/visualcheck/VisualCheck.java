package com.example.mobwright.visualcheck;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.PlayAnimationPayload;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import org.slf4j.Logger;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Plays a fixed script in a fresh flat world, saving a screenshot after each step, then closes the game. */
@Mod(value = "visual_check", dist = Dist.CLIENT)
public final class VisualCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final Minecraft minecraft = Minecraft.getInstance();
    private final Map<Integer, Runnable> script = new TreeMap<>();
    private boolean started;
    private int ticksInWorld;
    private volatile Mob brute;
    private volatile boolean slammed;

    public VisualCheck() {
        NeoForge.EVENT_BUS.addListener(this::onTick);

        at(40, () -> {
            command("gamerule doMobSpawning false");
            command("gamerule doDaylightCycle false");
            command("time set 3000");
            command("weather clear");
            command("tp @a 0.5 -60 0.5 0 5");
            onServer(level -> {
                brute = still(Mobs.spawnAny(level, "ember_brute", new Vec3(0.5, -60, 4.5), 180));
                still(Mobs.spawnAny(level, "frost_archer", new Vec3(3.5, -60, 5.5), 180));
                still(Mobs.spawnAny(level, "brood_mother", new Vec3(-3.5, -60, 6.5), 180));
            });
        });
        at(100, () -> shot("1-idle"));
        at(110, () -> onServer(level -> brute.swing(InteractionHand.MAIN_HAND)));
        at(116, () -> shot("2-attack"));
        at(140, () -> onServer(level -> PacketDistributor.sendToPlayersTrackingEntity(brute,
                new PlayAnimationPayload(brute.getId(), "slam"))));
        at(152, () -> shot("3-slam-raised"));
        at(156, () -> shot("4-slam-down"));
        at(180, () -> {
            // From the side, with the brute walking past.
            command("kill @e[type=!player,type=!zombie]");
            command("tp @a 5.5 -60 8.5 90 5");
            onServer(level -> brute.setNoAi(false));
        });
        // A mob has to have stood on the ground for a moment before it can plan a path.
        at(188, () -> onServer(level -> brute.getNavigation().moveTo(0.5, -60, 16.5, 1.3)));
        for (int i = 0; i < 4; i++) {
            int number = i;
            at(205 + i * 5, () -> shot("5-walk-" + number));
        }
        at(225, () -> onServer(level -> brute.kill()));
        for (int i = 0; i < 4; i++) {
            int number = i;
            at(231 + i * 5, () -> shot("6-death-" + number));
        }
        at(270, () -> {
            command("mobwright list");
            command("mobwright spawn ember_brut");
        });
        at(280, () -> shot("7-drops-and-chat"));
        // A real player hits a weakened brute until it answers with its slam (30% chance for each hit).
        at(290, () -> {
            command("gamemode survival @a");
            command("tp @a 0.5 -60 0.5 0 5");
            onServer(level -> {
                brute = still(Mobs.spawnAny(level, "ember_brute", new Vec3(0.5, -60, 4), 180));
                brute.setHealth(39);
            });
        });
        for (int i = 0; i < 25; i++) {
            at(300 + i * 2, () -> onServer(level -> {
                if (brute.getHealth() <= 0) return;
                brute.invulnerableTime = 0;
                brute.hurt(level.damageSources().playerAttack(level.players().getFirst()), 1);
            }));
        }
        for (int i = 0; i < 60; i++) {
            at(301 + i * 2, () -> onServer(level -> {
                float health = level.players().getFirst().getHealth();
                if (health < 20 && !slammed) {
                    slammed = true;
                    LOGGER.info("VISUAL CHECK: slam hit the player, {} health left", health);
                    minecraft.execute(() -> shot("8-slam-hits-player"));
                }
            }));
        }
        at(430, () -> {
            if (!slammed) LOGGER.error("VISUAL CHECK FAILED: the slam never hit the player");
            minecraft.stop();
        });
    }

    private static Mob still(Mob mob) {
        mob.setNoAi(true);
        return mob;
    }

    private void at(int tick, Runnable step) { script.put(tick, step); }

    private void onServer(Consumer<ServerLevel> work) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        server.execute(() -> work.accept(server.overworld()));
    }

    private void command(String command) { minecraft.player.connection.sendCommand(command); }

    private void shot(String name) {
        if (!name.contains("chat")) minecraft.gui.getChat().clearMessages(false);
        Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.getMainRenderTarget(), message -> {});
    }

    private void onTick(ClientTickEvent.Post event) {
        minecraft.options.pauseOnLostFocus = false;
        minecraft.options.onboardAccessibility = false;
        minecraft.options.tutorialStep = TutorialSteps.NONE;
        if (!started && minecraft.getOverlay() == null && minecraft.screen != null) {
            started = true;
            String name = "check-" + System.currentTimeMillis();
            minecraft.createWorldOpenFlows().createFreshLevel(name,
                    new LevelSettings(name, GameType.CREATIVE, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(),
                    new TitleScreen());
        }
        if (minecraft.level == null || minecraft.player == null || minecraft.getSingleplayerServer() == null) return;
        Runnable step = script.get(++ticksInWorld);
        if (step != null) step.run();
    }
}
