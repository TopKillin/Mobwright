package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.util.function.Predicate;

/** The wand, the manager and the mob editor. */
final class EditorCheck {
    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;

    EditorCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000", "weather clear",
                            "difficulty normal", "kill @e[type=!player]", "fill -10 -60 -10 12 -56 12 air", "gamemode creative @a", "clear @a",
                            "tp @a 0.5 -60 0.5 0 15", "mobwright wand", "summon cow 2.5 -60 4.5 {NoAI:1b}"}) {
                        check.command(command);
                    }
                }),
                new Step(40, () -> check.shot("90-wand")),
                new Step(5, () -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND)),
                new Step(15, () -> check.shot("91-manager")),
                new Step(5, () -> box(0).setValue("brute")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 42, 0)),
                new Step(20, () -> check.shot("92-manager-chosen")),
                new Step(5, () -> npcs.press("Copy")),
                new Step(5, () -> box(0).setValue("Stone Brute")),
                new Step(5, () -> check.shot("93-copy")),
                new Step(5, () -> npcs.press("Create")),
                new Step(30, () -> {
                    NpcCheck.expect(Mobs.definitions().containsKey("stone_brute"), "the copy is made");
                    check.shot("94-mob-look");
                }),
                new Step(5, () -> npcs.press("Stats")),
                new Step(5, () -> check.shot("95-mob-stats")),
                new Step(5, () -> box(0).setValue("25")),
                new Step(5, () -> npcs.press("Gear")),
                new Step(5, () -> check.shot("95b-mob-gear")),
                new Step(5, () -> npcs.press("Goals")),
                new Step(5, () -> check.shot("96-mob-goals-normal")),
                new Step(5, () -> npcs.press("Change it")),
                new Step(5, () -> npcs.press("Add a goal")),
                new Step(5, () -> check.shot("97-choose-goal")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 26 + 4 + 16 * 5 + 6, 0)), // the sixth one
                new Step(5, () -> check.shot("98-mob-goals")),
                new Step(5, () -> npcs.press("Targets")),
                new Step(5, () -> check.shot("99-mob-targets")),
                new Step(5, () -> npcs.press("Drops")),
                new Step(5, () -> npcs.press("Add drop")),
                new Step(5, () -> check.shot("99a-mob-drops")),
                new Step(5, () -> npcs.press("Boss")),
                new Step(5, () -> check.shot("99b-mob-boss")),
                new Step(5, () -> npcs.press("Skills")),
                new Step(5, () -> check.shot("99c-mob-skills")),
                new Step(5, () -> npcs.press("Add skill")),
                new Step(5, () -> check.shot("99c1-choose-when")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 26 + 4 + 16 * 10 + 6, 0)), // timer
                new Step(5, () -> {
                    NpcCheck.expect(minecraft.screen != null && minecraft.screen.getTitle().getString().equals("Skill"), "the skill editor opens");
                    npcs.press("Add action");
                }),
                new Step(5, () -> check.shot("99c2-choose-action")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 26 + 4 + 16 * 2 + 6, 0)), // heal
                new Step(5, () -> box(1).setValue("self")),
                new Step(5, () -> npcs.press("Add action")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 26 + 4 + 16 * 8 + 6, 0)), // remove-effect, which needs no target
                new Step(5, () -> check.shot("99c3-skill-actions")),
                new Step(5, () -> npcs.press("When, if and who")),
                new Step(5, () -> npcs.press("Add condition")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 26 + 4 + 16 * 1 + 6, 0)), // health-below
                new Step(5, () -> check.shot("99c4-skill-when")),
                new Step(5, () -> npcs.press("Done")),
                new Step(5, () -> check.shot("99c5-mob-skills-after")),
                new Step(5, () -> npcs.press("Save")),
                new Step(20, () -> {
                    check.shot("99d-mob-saved");
                    String text = read("mobs/stone_brute.yml");
                    NpcCheck.expect(text.contains("health: 25") && text.contains("- leap") && text.contains("skills:") && text.contains("emerald")
                            && text.contains("every: 5") && text.contains("health-below") && text.contains("heal: 5"), "it's saved: " + text);
                }),
                new Step(5, () -> npcs.press("Back")),
                new Step(10, () -> {
                    npcs.press("Use wand");
                    NpcCheck.expect(minecraft.screen == null, "the manager closes");
                }),
                new Step(10, () -> minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(new Vec3(-1.5, -60, 4.5), Direction.UP, new BlockPos(-2, -61, 4), false))),
                new Step(20, () -> {
                    check.shot("99e-placed");
                    click(entity -> entity.getName().getString().equals("Ember Brute"));
                }),
                new Step(15, () -> {
                    NpcCheck.expect(minecraft.screen != null && minecraft.screen.getTitle().getString().equals("Edit stone_brute"), "the wand opens its editor");
                    if (minecraft.screen != null) npcs.press("Close");
                }),
                new Step(5, () -> check.command("kill @e[type=zombie]")),
                new Step(5, () -> click(entity -> entity.getType() == EntityType.COW)),
                new Step(15, () -> {
                    check.shot("99f-new-from-cow");
                    box(0).setValue("my_cow");
                    npcs.press("Create");
                }),
                new Step(30, () -> {
                    NpcCheck.expect(Mobs.definitions().containsKey("my_cow") && Mobs.definitions().get("my_cow").base() == EntityType.COW, "a new mob from the cow");
                    npcs.press("Cow");
                }),
                new Step(15, () -> check.shot("99f2-base")),
                new Step(5, () -> minecraft.setScreen(null)),
                new Step(5, () -> check.command("mobwright manager")),
                new Step(15, () -> box(0).setValue("my_cow")),
                new Step(5, () -> minecraft.screen.mouseClicked(60, 42, 0)),
                new Step(5, () -> npcs.press("Delete")),
                new Step(30, () -> check.shot("99g-delete")),
                new Step(5, () -> npcs.press("Delete")),
                new Step(30, () -> {
                    check.shot("99h-deleted");
                    NpcCheck.expect(!Mobs.definitions().containsKey("my_cow"), "it's deleted");
                    NpcCheck.expect(Files.exists(MobwrightMod.folder().resolve("deleted/mobs-my_cow.yml")), "its text is kept");
                }),
                new Step(5, () -> npcs.press("Close")),
                new Step(5, () -> check.command("mobwright reload")),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 40;
    }

    private void click(Predicate<Entity> wanted) {
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity == minecraft.player || !wanted.test(entity)) continue;
            minecraft.gameMode.interactAt(minecraft.player, entity, new EntityHitResult(entity), InteractionHand.MAIN_HAND);
            return;
        }
        NpcCheck.expect(false, "that mob is there");
    }

    private EditBox box(int index) {
        return minecraft.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).skip(index).findFirst().orElseThrow();
    }

    private static String read(String file) {
        try {
            return Files.readString(MobwrightMod.folder().resolve(file));
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
