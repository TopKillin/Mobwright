package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.npc.NpcEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The NPC part of the check. Clicks a real NPC and presses the real buttons. */
final class NpcCheck {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final VisualCheck check;
    private final Minecraft minecraft;

    NpcCheck(VisualCheck check, Minecraft minecraft) {
        this.check = check;
        this.minecraft = minecraft;
    }

    private record Step(int pause, Runnable work) {}

    void addSteps(int tick) {
        Path file = MobwrightMod.folder().resolve("npcs/old_tom.yml");
        Step[] steps = {
                new Step(0, () -> {
                    write("npcs/check.yml", """
                            slim: { name: Slim, slim: true, equipment: { head: golden_helmet, chest: golden_chestplate } }
                            brute: { name: "&cModel NPC", title: "&7With a title", model: ember_brute, scale: 0.8 }
                            famous: { name: Player skin, player-skin: jeb_ }
                            """);
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000", "weather clear",
                            "kill @e[type=!player]", "fill -10 -60 -10 12 -56 12 air", "gamemode creative @a", "clear @a", "mobwright reload"}) {
                        check.command(command);
                    }
                    place("old_tom", -0.5);
                    place("slim", -2.5);
                    place("brute", 1.5);
                    place("famous", 3.5);
                    check.command("tp @a 0.5 -60 0.5 0 5");
                }),
                new Step(80, () -> check.shot("11-npcs")),
                new Step(5, () -> click("Old Tom")),
                new Step(10, () -> check.shot("12-dialog")),
                new Step(5, () -> key(GLFW.GLFW_KEY_2)),
                new Step(10, () -> check.shot("13-dialog-next")),
                new Step(5, () -> press("1. Thank you!")),
                new Step(10, () -> {
                    expect(minecraft.screen == null, "the dialog closes");
                    expect(minecraft.player.getInventory().countItem(Items.COOKED_COD) == 3, "Tom gave three cod");
                }),
                new Step(5, () -> check.command("mobwright npc edit old_tom")),
                new Step(15, () -> check.shot("14-editor-look")),
                new Step(5, () -> {
                    box(0).setValue("&bYoung Tom");

                }),
                new Step(5, () -> press("Gear")),
                new Step(5, () -> box(2).setValue("diamond_helmet")),
                new Step(10, () -> check.shot("15-editor-gear")),
                new Step(5, () -> press("Behaviour")),
                new Step(5, () -> check.shot("16-editor-behaviour")),
                new Step(5, () -> press("Dialog")),
                new Step(5, () -> check.shot("17-editor-dialog")),
                new Step(5, () -> press("New page")),
                new Step(5, () -> press("Save")),
                new Step(10, () -> {
                    check.shot("18-editor-mistake");
                    expect(!read(file).contains("Young Tom"), "nothing is saved while there's a mistake");
                }),
                new Step(5, () -> press("Delete")),
                new Step(5, () -> press("Save")),
                new Step(10, () -> {
                    check.shot("19-editor-saved");
                    String text = read(file);
                    expect(text.contains("Young Tom") && text.contains("diamond_helmet") && text.startsWith("# An NPC."), "it's saved");
                    LOGGER.info("VISUAL CHECK: the file is now\n{}", text);
                }),
                new Step(5, () -> press("Close")),
                new Step(10, () -> {
                    expect(minecraft.screen == null, "the editor closes");
                    check.shot("20-changed-in-the-world");
                }),
                new Step(5, () -> check.command("mobwright npc create night_guard")),
                new Step(15, () -> check.shot("21-created")),
                new Step(5, () -> expect(minecraft.screen != null, "create opens the editor")),
                new Step(5, () -> press("Close")),
                new Step(5, () -> check.command("mobwright npc remove")),
                // The way most people will open it: Shift + right-click.
                new Step(5, () -> minecraft.options.keyShift.setDown(true)),
                new Step(5, () -> click("Model NPC")),
                new Step(5, () -> minecraft.options.keyShift.setDown(false)),
                new Step(10, () -> check.shot("22-editor-model")),
                new Step(5, () -> {
                    copy("skins/old_tom.png", "skins/A new one.png");
                    press("Find new files");
                }),
                new Step(200, () -> press("Normal")),
                new Step(5, () -> {
                    press("a_new_one"); // the skin button shows it now
                    check.shot("23-new-skin-found");
                }),
                new Step(5, () -> press("Close")),
                new Step(5, () -> {
                    expect(minecraft.screen != null, "it warns about unsaved changes");
                    check.shot("24-unsaved");
                    box(0).setValue("Changed again");
                    press("Close");
                    expect(minecraft.screen != null, "it warns again after another change");
                }),
                new Step(5, () -> press("Close")),
                new Step(5, () -> expect(minecraft.screen == null, "the second Close works")),
                new Step(5, minecraft::stop),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
    }

    private void place(String id, double x) {
        check.command("execute in overworld positioned " + x + " -60 4.5 rotated 180 0 run mobwright npc place " + id);
    }

    /** Like a right-click: the game tells the server, and the server decides what happens. */
    private void click(String name) {
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof NpcEntity && entity.getName().getString().equals(name)) {
                minecraft.gameMode.interactAt(minecraft.player, entity, new EntityHitResult(entity), InteractionHand.MAIN_HAND);
                return;
            }
        }
        expect(false, "there is an NPC called " + name);
    }

    private void key(int key) {
        expect(minecraft.screen != null, "a screen is open");
        if (minecraft.screen != null) minecraft.screen.keyPressed(key, 0, 0);
    }

    private void press(String label) {
        if (minecraft.screen != null) {
            for (var child : minecraft.screen.children()) {
                if (child instanceof AbstractButton button && button.active && button.getMessage().getString().equals(label)) {
                    button.onPress();
                    return;
                }
            }
        }
        expect(false, "there is a button called " + label);
    }

    private EditBox box(int index) {
        return minecraft.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).skip(index).findFirst().orElseThrow();
    }

    private static void expect(boolean ok, String what) {
        if (ok) LOGGER.info("VISUAL CHECK: ok, {}", what);
        else LOGGER.error("VISUAL CHECK FAILED: expected that {}", what);
    }

    private static void write(String file, String text) {
        try {
            Files.writeString(MobwrightMod.folder().resolve(file), text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void copy(String from, String to) {
        try {
            Files.copy(MobwrightMod.folder().resolve(from), MobwrightMod.folder().resolve(to));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
