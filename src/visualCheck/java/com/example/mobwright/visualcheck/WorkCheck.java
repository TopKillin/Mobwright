package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import com.example.mobwright.work.TaskBoard;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;

/** The example workers: a field, a tree, and a cottage that's ordered in a dialog. */
final class WorkCheck {
    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;

    WorkCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    private static int count(ServerLevel level, BlockPos chest, net.minecraft.world.item.Item item) {
        return level.getBlockEntity(chest) instanceof Container container ? container.countItem(item) : 0;
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        BlockPos farmChest = new BlockPos(-10, -60, 4);
        BlockPos woodChest = new BlockPos(12, -60, 4);
        BlockPos buildChest = new BlockPos(5, -60, 8);
        Step[] steps = {
                new Step(0, () -> {
                    try { // so it doesn't take five minutes
                        String workers = Files.readString(MobwrightMod.folder().resolve("npcs/workers.yml"));
                        NpcCheck.write("npcs/workers.yml", workers.replace("speed: 2 ", "speed: 8 "));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000", "weather clear",
                            "gamemode creative @a", "clear @a", "kill @e[type=!player]", "mobwright reload", "tp @a -7.5 -60 12 180 20",
                            "fill -9 -61 0 -5 -61 3 farmland[moisture=7]", "fill -9 -60 0 -5 -60 2 wheat[age=7]", "setblock -10 -61 2 water",
                            "setblock 12 -61 -1 dirt", "place feature oak 12 -60 -1", "setblock -10 -60 4 chest", "setblock 12 -60 4 chest", "setblock 5 -60 8 chest"}) {
                        check.command(command);
                    }
                }),
                new Step(10, () -> {
                    check.onServer(level -> {
                        Container chest = (Container) level.getBlockEntity(buildChest);
                        List<ItemStack> items = List.of(new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.SPRUCE_PLANKS, 30), new ItemStack(Items.SPRUCE_LOG, 12),
                                new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.SPRUCE_STAIRS, 42), new ItemStack(Items.SPRUCE_SLAB, 7), new ItemStack(Items.GLASS_PANE, 5),
                                new ItemStack(Items.SPRUCE_DOOR), new ItemStack(Items.RED_BED), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.FURNACE),
                                new ItemStack(Items.CHEST), new ItemStack(Items.TORCH, 2));
                        for (int i = 0; i < items.size(); i++) chest.setItem(i, items.get(i));
                    });
                }),
                new Step(20, () -> {
                    check.command("execute positioned -7.5 -60 6.5 run mobwright npc place farmhand");
                    check.command("execute positioned 10.5 -60 4.5 run mobwright npc place forester");
                }),
                new Step(60, () -> check.shot("60-harvest")),
                new Step(700, () -> {
                    check.shot("61-planted-again");
                    check.onServer(level -> {
                        NpcCheck.expect(count(level, farmChest, Items.WHEAT) == 15, "15 wheat are in the chest: " + count(level, farmChest, Items.WHEAT));
                        NpcCheck.expect(count(level, woodChest, Items.OAK_LOG) >= 4, "the tree is in the chest: " + count(level, woodChest, Items.OAK_LOG));
                        NpcCheck.expect(level.getBlockState(new BlockPos(12, -60, -1)).is(Blocks.OAK_SAPLING), "there's a new sapling");
                    });
                }),
                new Step(5, () -> check.command("tp @a 10.5 -60 8 180 10")),
                new Step(10, () -> check.shot("62-forester")),
                new Step(5, () -> npcs.click("Asta")),
                new Step(10, () -> check.shot("63-how-is-the-work-going")),
                new Step(5, () -> minecraft.setScreen(null)),

                // The carpenter builds where the player stands.
                new Step(5, () -> check.command("tp @a 0.5 -60 13.5 180 10")),
                new Step(10, () -> check.command("execute positioned 2.5 -60 11.5 run mobwright npc place carpenter")),
                new Step(20, () -> npcs.click("Bram")),
                new Step(10, () -> {
                    check.shot("64-order-a-cottage");
                    npcs.press("1. Build me a cottage right here");
                }),
                new Step(5, () -> minecraft.setScreen(null)),
                new Step(2, () -> check.shot("65-outline")),
                new Step(5, () -> check.command("tp @a 4.5 -58 24.5 165 15")),
                new Step(15, () -> check.shot("66-outline-from-outside")),
                new Step(350, () -> check.shot("67-walls")),
                new Step(200, () -> check.shot("68-more")),
                new Step(1600, () -> {
                    check.shot("69-cottage");
                    check.onServer(level -> NpcCheck.expect(TaskBoard.of(level).tasks().isEmpty(), "the cottage is finished: "
                            + TaskBoard.of(level).tasks().stream().map(task -> task.describe(level) + " " + task.problem()).toList()));
                }),
                new Step(5, () -> check.command("tp @a 0.5 -60 15.5 180 20")),
                new Step(15, () -> check.shot("70-inside")),
                new Step(5, () -> check.command("mobwright task dig -14 -61 14 -10 -64 18")),
                new Step(5, () -> check.command("tp @a -7 -58 22 130 35")),
                new Step(5, () -> check.command("mobwright task list")),
                new Step(300, () -> check.shot("71-digging")),

                new Step(5, () -> check.command("mobwright npc edit carpenter")),
                new Step(10, () -> npcs.press("Role")),
                new Step(5, () -> check.shot("72-editor")),
                new Step(5, () -> npcs.press("hauler")),
                new Step(5, () -> npcs.press("Save")),
                new Step(15, () -> {
                    check.shot("73-editor-saved");
                    minecraft.setScreen(null);
                }),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
