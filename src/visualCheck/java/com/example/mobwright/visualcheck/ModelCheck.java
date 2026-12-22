package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.PlayAnimationPayload;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Models that come from the server, items on bones, and which animation plays when. The game pretends it has no model files itself. */
final class ModelCheck {
    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;
    private volatile Mob brute;
    private volatile Mob walker;

    ModelCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    private static long cached(Minecraft minecraft) {
        Path cache = minecraft.gameDirectory.toPath().resolve("mobwright-cache");
        try (Stream<Path> files = Files.list(cache)) {
            return files.count();
        } catch (IOException e) {
            return 0;
        }
    }

    private static Mob still(Mob mob) {
        mob.setNoAi(true);
        return mob;
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "textures/entity/ember_brute.png");
        Step[] steps = {
                new Step(0, () -> {
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000", "weather clear",
                            "gamemode creative @a", "kill @e[type=!player]", "tp @a 0.5 -60 0.5 0 5"}) {
                        check.command(command);
                    }
                    NpcCheck.expect(cached(minecraft) == 10, "the server sent 10 files: " + cached(minecraft));
                    NpcCheck.expect(minecraft.getResourceManager().getResource(texture).isPresent(), "the texture can be found");
                    NpcCheck.write("mobs/models.yml", """
                            armed:
                              base: skeleton
                              name: "Armed"
                              model: ember_brute
                              fire-proof: true
                              equipment: { hand: iron_axe, offhand: shield, head: carved_pumpkin }
                              attach:
                                body: { item: diamond_sword, rotate: [0, 0, 90], move: [0, 6, -6], scale: 1.2 }
                                head: head
                            walker:
                              base: zombie
                              name: "Walks with slam"
                              model: ember_brute
                              fire-proof: true
                              goals: []
                              targets: []
                              attach: { right_hand: { item: torch }, left_hand: bow }
                              animations: { walk: slam }
                            """);
                    NpcCheck.write("npcs/model.yml", """
                            talker:
                              name: Talker
                              model: ember_brute
                              scale: 0.6
                              animations: { talk: slam, idle: none }
                              dialog: { start: { text: "Hello!" } }
                            """);
                    check.command("mobwright reload");
                }),
                new Step(20, () -> check.onServer(level -> brute = still(Mobs.spawnAny(level, "ember_brute", new Vec3(0.5, -60, 4.5), 180)))),
                new Step(8, () -> check.shot("80-rising")),
                new Step(40, () -> check.shot("81-sword-in-hand")),
                new Step(5, () -> check.command("tp @a 3.5 -60 4.5 90 5")),
                new Step(10, () -> check.shot("82-from-its-left")),
                new Step(5, () -> check.command("tp @a -2.5 -60 4.5 -90 5")),
                new Step(10, () -> check.shot("83-from-its-right")),
                new Step(5, () -> {
                    check.command("tp @a 0.5 -60 0.5 0 5");
                    check.onServer(level -> PlayAnimationPayload.send(brute, "swipe"));
                }),
                new Step(5, () -> check.shot("84-swipe")),
                new Step(20, () -> check.onServer(level -> brute.hurt(level.damageSources().generic(), 1))),
                new Step(3, () -> check.shot("85-hurt")),
                new Step(20, () -> check.onServer(level -> brute.swing(InteractionHand.MAIN_HAND))),
                new Step(4, () -> check.shot("86-attack")),
                new Step(20, () -> check.onServer(level -> {
                    brute.discard();
                    still(Mobs.spawnAny(level, "armed", new Vec3(2, -60, 4.5), 180));
                    still(Mobs.spawnAny(level, "armed", new Vec3(-1.5, -60, 4.5), 0));
                })),
                new Step(40, () -> check.shot("87-armed-front-and-back")),
                new Step(5, () -> {
                    check.command("kill @e[type=!player]");
                    check.command("tp @a 5.5 -60 8.5 90 5");
                    check.onServer(level -> walker = Mobs.spawnAny(level, "walker", new Vec3(0.5, -60, 4.5), 0));
                }),
                new Step(50, () -> check.onServer(level -> walker.getNavigation().moveTo(0.5, -60, 16.5, 1))),
                new Step(22, () -> check.shot("88-walk-is-slam-1")),
                new Step(7, () -> check.shot("89-walk-is-slam-2")),
                new Step(5, () -> {
                    check.command("kill @e[type=!player]");
                    check.command("tp @a 0.5 -60 0.5 0 5");
                    check.command("execute positioned 0.5 -60 3.5 rotated 180 0 run mobwright npc place talker");
                }),
                new Step(30, () -> npcs.click("Talker")),
                new Step(11, () -> check.shot("90-talking")),
                new Step(20, () -> {
                    minecraft.setScreen(null);
                    try { // paint the texture blue, and the player must see it without F3+T
                        File file = MobwrightMod.folder().resolve("models/ember_brute.png").toFile();
                        BufferedImage image = ImageIO.read(file);
                        BufferedImage blue = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        for (int x = 0; x < image.getWidth(); x++) {
                            for (int y = 0; y < image.getHeight(); y++) blue.setRGB(x, y, image.getRGB(x, y) & 0xFF00FFFF | 0xFF);
                        }
                        ImageIO.write(blue, "png", file);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    check.command("mobwright reload");
                }),
                new Step(30, () -> {
                    NpcCheck.expect(cached(minecraft) == 11, "only the changed file was sent: " + cached(minecraft));
                    check.shot("91-blue-after-reload");
                }),
                new Step(5, () -> check.command("mobwright npc edit talker")),
                new Step(10, () -> npcs.press("Find new files")),
                new Step(20, () -> check.shot("92-editor")),
                new Step(5, () -> minecraft.setScreen(null)),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
