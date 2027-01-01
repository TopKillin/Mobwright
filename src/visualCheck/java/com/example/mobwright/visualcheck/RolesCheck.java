package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The real classes and jobs of Spellwright, in an item and a forge of Itemwright, and in what an NPC says. */
final class RolesCheck {
    private static final BlockPos FORGE = new BlockPos(0, -60, 3);

    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;
    private volatile double xp;

    RolesCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    private static Path items(String name) { return MobwrightMod.folder().resolveSibling("itemwright").resolve(name); }

    private boolean hasButton(String text) {
        return minecraft.screen != null && minecraft.screen.children().stream().anyMatch(child -> child instanceof AbstractButton button && button.getMessage().getString().equals(text));
    }

    private void choose(String name) {
        for (var child : minecraft.screen.children()) {
            if (!(child instanceof ObjectSelectionList<?> list)) continue;
            for (var row : list.children()) {
                if (!row.getNarration().getString().startsWith(name + ".")) continue;
                row.mouseClicked(0, 0, 0);
                return;
            }
        }
        NpcCheck.expect(false, "there is a choice called " + name);
    }

    private void expectDamage(double damage, String when) {
        check.onServer(level -> {
            double now = level.players().getFirst().getAttributeValue(Attributes.ATTACK_DAMAGE);
            NpcCheck.expect(Math.abs(now - damage) < 0.01, "the staff does " + damage + " damage " + when + ": " + now);
        });
    }

    private void expectTooltip(String line) {
        List<String> lines = minecraft.player.getInventory().getItem(0).getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL)
                .stream().map(Component::getString).map(text -> text.replaceAll("\u00a7.", "")).toList();
        NpcCheck.expect(lines.contains(line), "the item says who can use it: " + lines);
    }

    private static double smithXp(ServerPlayer player) {
        try {
            return (double) Class.forName("com.example.magicspells.progression.Jobs").getMethod("xp", ServerPlayer.class, String.class).invoke(null, player, "smith");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    try {
                        Files.writeString(items("items/check-roles.yml"), "check_staff:\n  item: iron_sword\n  name: Staff\n  lore: [ \"&7Made for the check\" ]\n  needs: { class: fire_mage }\n  stats: { damage: 12 }\n");
                        Files.writeString(items("forges/check-roles.yml"), "check_forge:\n  name: Smithy\n  needs: { sponge: 1 }\n  crafts: [ { items: { iron_ingot: 2 }, gives: check_staff, time: 1, needs: { job-level: { smith: 3 } } } ]\n");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    NpcCheck.write("npcs/roles.yml", """
                            master:
                              name: Master
                              dialog:
                                start:
                                  text: "You are a %player:class%, smith level %player:job-level:smith%"
                                  answers:
                                    - { text: Teach me fire, needs: { class: fire_mage } }
                                    - { text: Teach me ice, needs: { class: frost_mage } }
                                    - { text: Bye }
                            """);
                    NpcCheck.write("mobs/roles.yml", "class_imp:\n  base: zombie\n  skills:\n    - { when: hurt, if: { class: fire_mage, job-level: { smith: 2 } }, target: self, do: [ heal: 1 ] }\n");
                    for (String command : new String[]{"gamerule doMobSpawning false", "time set 3000", "kill @e[type=!player]", "clear @a", "tp @a 0.5 -60 0.5 0 10",
                            "ms reload", "ms class set @s frost_mage", "itemwright reload", "mobwright reload", "gamemode survival @a", "itemwright give @s check_staff"}) check.command(command);
                }),
                new Step(80, () -> {
                    minecraft.setScreen(null);
                    minecraft.player.getInventory().selected = 0;
                }),
                new Step(15, () -> {
                    expectDamage(1, "for a Frost Mage");
                    expectTooltip("Needs Fire Mage");
                    check.onServer(level -> level.players().getFirst().getMainHandItem().setDamageValue(9)); // then the game adds the stats again
                    minecraft.setScreen(new InventoryScreen(minecraft.player));
                }),
                new Step(5, () -> {
                    check.shot("r1-inventory");
                    expectDamage(1, "after it wore down a bit");
                    minecraft.setScreen(null);
                    npcs.place("master", 2.5);
                    check.command("tp @a 2.5 -60 2.5 0 10"); // in Survival you have to be close
                }),
                new Step(20, () -> npcs.click("Master")),
                new Step(10, () -> {
                    check.shot("r2-frost-mage-talks");
                    NpcCheck.expect(hasButton("1. Teach me ice") && hasButton("2. Bye") && !hasButton("3. Bye"), "a Frost Mage sees the right answers");
                    minecraft.setScreen(null);
                    check.command("ms class set @s fire_mage");
                }),
                new Step(10, () -> {
                    expectDamage(12, "for a Fire Mage");
                    npcs.click("Master");
                }),
                new Step(10, () -> {
                    check.shot("r3-fire-mage-talks");
                    NpcCheck.expect(hasButton("1. Teach me fire") && hasButton("2. Bye") && !hasButton("3. Bye"), "a Fire Mage sees the other one");
                    minecraft.setScreen(null);
                    check.command("setblock 0 -60 3 itemwright:forge");
                    check.command("setblock 1 -60 3 sponge");
                    check.command("give @s iron_ingot 4");
                }),
                new Step(10, () -> check.onServer(level -> level.players().getFirst().openMenu(level.getBlockState(FORGE).getMenuProvider(level, FORGE)))),
                new Step(10, () -> {
                    check.shot("r4-forge");
                    // The second place of the hotbar, with a shift-click.
                    minecraft.gameMode.handleInventoryMouseClick(minecraft.player.containerMenu.containerId, 14 + 27 + 1, 0, ClickType.QUICK_MOVE, minecraft.player);
                }),
                new Step(30, () -> {
                    check.shot("r5-not-a-smith");
                    check.onServer(level -> {
                        NpcCheck.expect(level.players().getFirst().containerMenu.getSlot(9).getItem().isEmpty(), "nothing is made without the job level");
                        NpcCheck.expect(level.players().getFirst().containerMenu.getSlot(0).hasItem(), "the iron is in the grid");
                    });
                    check.command("ms job set @s smith 3");
                }),
                new Step(5, () -> check.onServer(level -> xp = smithXp(level.players().getFirst()))),
                new Step(60, () -> {
                    check.shot("r6-smith");
                    check.onServer(level -> {
                        ServerPlayer player = level.players().getFirst();
                        NpcCheck.expect(player.containerMenu.getSlot(9).hasItem(), "a smith makes it");
                        NpcCheck.expect(smithXp(player) > xp, "and learns from it: " + xp + " to " + smithXp(player));
                    });
                    minecraft.player.closeContainer();
                    check.command("gamemode creative @a");
                    check.command("mobwright npc edit master");
                }),
                new Step(20, () -> npcs.press("Dialog")),
                new Step(5, () -> {
                    check.shot("r7-answers");
                    npcs.press("some");
                }),
                new Step(5, () -> {
                    check.shot("r8-who-is-it-for");
                    npcs.press("v");
                }),
                new Step(5, () -> {
                    check.shot("r9-which-class");
                    choose("cleric");
                }),
                new Step(5, () -> npcs.press("Done")),
                new Step(5, () -> npcs.press("Save")),
                new Step(15, () -> {
                    check.shot("r10-saved");
                    check.onServer(level -> NpcCheck.expect(Mobs.npcs().get("master").dialog().start().answers().getFirst().needs().all().getFirst().names().equals(List.of("cleric")), "the answer is for clerics now"));
                }),
                new Step(5, () -> npcs.press("Role")),
                new Step(5, () -> npcs.press("Close")),
                new Step(5, () -> check.command("mobwright edit class_imp")),
                new Step(20, () -> npcs.press("Skills")),
                new Step(5, () -> npcs.press("hurt if class, job-level: heal")),
                new Step(5, () -> {
                    check.shot("r11-conditions");
                    NpcCheck.expect(hasButton("class") && hasButton("job-level"), "the skill editor shows both conditions");
                }),
                new Step(5, () -> {
                    minecraft.setScreen(null);
                    try {
                        Files.deleteIfExists(items("items/check-roles.yml"));
                        Files.deleteIfExists(items("forges/check-roles.yml"));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
