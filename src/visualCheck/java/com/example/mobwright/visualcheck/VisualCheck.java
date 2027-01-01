package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Plays a fixed script in a fresh flat world, saving a screenshot after each step, then closes the game. */
@Mod(value = "visual_check", dist = Dist.CLIENT)
public final class VisualCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Some are aimed at the one who hit the mob, some fly where the mob looks, and the last ones are for the mob itself. */
    private static final List<String> SPELLS = List.of("pain", "fireball", "lightning", "magic-missile", "explosive-arrow", "seeker", "frost-beam", "heal", "stoneskin");
    private static final Set<String> ON_SELF = Set.of("heal", "stoneskin");

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Map<Integer, Runnable> script = new TreeMap<>();
    private boolean started;
    private int ticksInWorld;
    private volatile Mob brute;
    private volatile float lowestHealth;
    private volatile boolean slammed;

    public VisualCheck() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
        int tick = 40;
        String only = System.getProperty("visualCheck.only", "");
        if (only.isEmpty()) tick = mobsAndSpells();
        NpcCheck npcs = new NpcCheck(this, minecraft);
        if (only.isEmpty() || only.equals("npcs")) tick = npcs.addSteps(tick);
        if (only.isEmpty() || only.equals("editor")) tick = new EditorCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("jobs")) tick = new JobCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("work")) tick = new WorkCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("spawning")) tick = new SpawningCheck(this, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("stealth")) tick = new StealthCheck(this, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("effects")) tick = new EffectCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("roles")) tick = new RolesCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("customers")) tick = new CustomerCheck(this, npcs, minecraft).addSteps(tick);
        if (only.isEmpty() || only.equals("items")) tick = new ItemCheck(this, minecraft).addSteps(tick); // last, because it ends with a night full of monsters
        if (only.equals("models")) tick = new ModelCheck(this, npcs, minecraft).addSteps(tick); // not in the full check, see build.gradle
        at(tick + 5, minecraft::stop);
    }

    /** Returns the tick at which it's done. */
    private int mobsAndSpells() {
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
            command("kill @e[type=!player]");
            command("gamemode creative @a");
            command("tp @a 0.5 -60 0.5 0 5");
            command("mobwright spawner place brute_lair 0 -60 7");
        });
        at(470, () -> command("mobwright spawner list"));
        at(480, () -> shot("9-spawner-chat"));

        // With Spellwright in run/visual-check/mods: one mob for each spell, each aiming at the player.
        at(490, () -> {
            command("mobwright spawner remove");
            command("kill @e[type=!player]");
            command("gamemode survival @a");
        });
        int tick = 520;
        for (String spell : SPELLS) {
            // The fireball leaves fire behind, which would hurt the player during the next spells.
            at(tick - 5, () -> {
                command("fill -10 -60 -10 12 -56 12 air");
                onServer(level -> level.players().getFirst().clearFire());
            });
            at(tick, () -> onServer(level -> {
                ServerPlayer player = level.players().getFirst();
                player.setHealth(20);
                player.invulnerableTime = 0;
                player.removeAllEffects();
                brute = still(Mobs.spawnAny(level, "caster_" + spell.replace('-', '_'), new Vec3(3.5, -60, 7.5), 0));
                brute.setHealth(10);
                brute.setTarget(player);
                brute.hurt(level.damageSources().playerAttack(player), 1);
                lowestHealth = player.getHealth();
            }));
            // Checked every tick, because a player who has eaten heals again quickly.
            for (int later = 1; later < 50; later++) {
                at(tick + later, () -> onServer(level -> lowestHealth = Math.min(lowestHealth, level.players().getFirst().getHealth())));
            }
            at(tick + 6, () -> shot("10-spell-" + spell));
            at(tick + 50, () -> onServer(level -> {
                ServerPlayer player = level.players().getFirst();
                LOGGER.info("VISUAL CHECK: {}: player went down to {} health and has {}, caster has {} health and {}", spell, lowestHealth,
                        player.getActiveEffects(), brute.getHealth(), brute.getActiveEffects());
                boolean worked = switch (spell) {
                    case "frost-beam" -> player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
                    case "heal" -> brute.getHealth() > 10;
                    case "stoneskin" -> {
                        float before = brute.getHealth();
                        brute.invulnerableTime = 0;
                        brute.hurt(level.damageSources().generic(), 4);
                        yield before - brute.getHealth() < 2.1; // half damage
                    }
                    default -> lowestHealth < 20;
                };
                if (!worked) LOGGER.error("VISUAL CHECK FAILED: {} did nothing", spell);
                brute.discard();
            }));
            tick += 60;
        }
        return tick;
    }

    private static void writeCasters() {
        StringBuilder yaml = new StringBuilder();
        for (String spell : SPELLS) {
            yaml.append("""
                    caster_%s:
                      base: zombie
                      name: "casts %s"
                      fire-proof: true
                      skills:
                        - when: hurt
                          target: %s
                          do: [ cast-spell: %s ]
                    """.formatted(spell.replace('-', '_'), spell, ON_SELF.contains(spell) ? "self" : "attacker", spell));
        }
        try {
            Files.writeString(MobwrightMod.folder().resolve("mobs/visual-check.yml"), yaml);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Mob still(Mob mob) {
        mob.setNoAi(true);
        return mob;
    }

    void at(int tick, Runnable step) { script.put(tick, step); }

    void onServer(Consumer<ServerLevel> work) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        server.execute(() -> work.accept(server.overworld()));
    }

    void command(String command) { minecraft.player.connection.sendCommand(command); }

    void shot(String name) {
        if (!name.contains("chat")) minecraft.gui.getChat().clearMessages(false);
        Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.getMainRenderTarget(), message -> {});
    }

    private void onTick(ClientTickEvent.Post event) {
        minecraft.options.pauseOnLostFocus = false;
        minecraft.options.onboardAccessibility = false;
        minecraft.options.tutorialStep = TutorialSteps.NONE;
        if (!started && minecraft.getOverlay() == null && minecraft.screen != null) {
            started = true;
            writeCasters();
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
