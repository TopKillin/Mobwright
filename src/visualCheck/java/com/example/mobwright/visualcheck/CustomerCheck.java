package com.example.mobwright.visualcheck;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.npc.Role;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Chooses in the editor who can buy, who sees a trade and who can hire, and then tries it as a customer. */
final class CustomerCheck {
    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;

    CustomerCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    private List<AbstractButton> buttons(String label) {
        return minecraft.screen == null ? List.of() : minecraft.screen.children().stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast)
                .filter(button -> button.active && button.getMessage().getString().equals(label)).toList();
    }

    /** A real click with the mouse in the middle of it, so it also fails if something lies on top. */
    private void click(String label, int number) {
        List<AbstractButton> found = buttons(label);
        NpcCheck.expect(found.size() > number, "there are more than " + number + " buttons called " + label + ": " + found.size());
        if (found.size() <= number) return;
        AbstractButton button = found.get(number);
        NpcCheck.expect(button.getX() >= 0 && button.getRight() <= minecraft.screen.width && button.getBottom() <= minecraft.screen.height, label + " fits on the screen");
        minecraft.screen.mouseClicked(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, 0);
    }

    private void choose(String name) {
        if (minecraft.screen != null) {
            for (var child : minecraft.screen.children()) {
                if (!(child instanceof ObjectSelectionList<?> list)) continue;
                for (var row : list.children()) {
                    if (!row.getNarration().getString().startsWith(name + ".")) continue;
                    row.mouseClicked(0, 0, 0);
                    return;
                }
            }
        }
        NpcCheck.expect(false, "there is a choice called " + name);
    }

    private void expectOffers(int amount, String who) {
        int offers = minecraft.screen instanceof MerchantScreen shop ? shop.getMenu().getOffers().size() : 0;
        NpcCheck.expect(offers == amount, who + " sees " + amount + " trades: " + offers);
        minecraft.player.closeContainer();
    }

    private void expectHired(boolean hired) {
        check.onServer(level -> {
            var helpers = level.getEntitiesOfClass(NpcEntity.class, new AABB(-20, -64, -20, 20, -40, 20), npc -> npc.getName().getString().equals("Helper"));
            NpcCheck.expect(helpers.size() == 1 && helpers.getFirst().isHired() == hired, "the helper is hired: " + hired);
        });
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    NpcCheck.write("npcs/customers.yml", """
                            seller:
                              name: Seller
                              role:
                                type: trader
                                trades:
                                  - { item: bread, price: 1 emerald }
                                  - { item: anvil, price: 5 emerald }
                            helper:
                              name: Helper
                              role: { type: follower }
                            """);
                    for (String command : new String[]{"gamerule doMobSpawning false", "time set 3000", "kill @e[type=!player]", "clear @a", "gamemode creative @a", "tp @a 0.5 -60 1.5 0 10",
                            "ms class set @s frost_mage", "ms job set @s smith 1", "mobwright reload"}) check.command(command);
                    npcs.place("seller", -0.5);
                    npcs.place("helper", 1.5);
                }),
                // Before anything is chosen, everyone sees everything.
                new Step(60, () -> npcs.click("Seller")),
                new Step(10, () -> {
                    check.shot("t1-shop-for-everyone");
                    expectOffers(2, "at first everyone");
                    check.command("mobwright npc edit seller");
                }),
                new Step(20, () -> click("Role", 0)),
                new Step(5, () -> {
                    check.shot("t2-trader");
                    NpcCheck.expect(buttons("all").size() == 3, "one button for the shop and one for each trade: " + buttons("all").size());
                    click("all", 0);
                }),
                new Step(5, () -> click("v", 0)),
                new Step(5, () -> choose("fire_mage")),
                new Step(5, () -> {
                    check.shot("t3-who-can-buy");
                    click("Done", 0);
                }),
                new Step(5, () -> click("all", 1)), // the anvil: the shop itself says "some" now
                new Step(5, () -> click("v", 1)),
                new Step(5, () -> choose("smith")),
                new Step(5, () -> {
                    check.shot("t4-who-sees-the-trade");
                    click("Done", 0);
                }),
                new Step(5, () -> click("Save", 0)),
                new Step(15, () -> {
                    check.shot("t5-trader-saved");
                    check.onServer(level -> {
                        Role.Trader trader = (Role.Trader) Mobs.npcs().get("seller").role();
                        NpcCheck.expect(trader.needs().all().size() == 1 && trader.trades().get(0).needs().isEmpty() && trader.trades().get(1).needs().all().size() == 1,
                                "the shop and only the anvil have needs: " + trader);
                    });
                    click("Close", 0);
                }),
                new Step(5, () -> npcs.click("Seller")),
                new Step(10, () -> {
                    check.shot("t6-frost-mage-chat");
                    NpcCheck.expect(minecraft.screen == null, "a Frost Mage can't open the shop");
                    check.command("ms class set @s fire_mage");
                }),
                new Step(10, () -> npcs.click("Seller")),
                new Step(10, () -> {
                    check.shot("t7-fire-mage");
                    expectOffers(1, "a Fire Mage who isn't a smith");
                    check.command("ms job set @s smith 10");
                }),
                new Step(10, () -> npcs.click("Seller")),
                new Step(10, () -> {
                    check.shot("t8-smith");
                    expectOffers(2, "a Fire Mage with Smith level 10");
                    check.command("mobwright npc edit helper");
                }),

                new Step(20, () -> click("Role", 0)),
                new Step(5, () -> {
                    check.shot("t9-follower");
                    click("all", 0);
                }),
                new Step(5, () -> click("v", 0)),
                new Step(5, () -> choose("cleric")),
                new Step(5, () -> click("Done", 0)),
                new Step(5, () -> click("Save", 0)),
                new Step(15, () -> {
                    check.shot("t10-follower-saved");
                    click("Close", 0);
                }),
                new Step(5, () -> npcs.click("Helper")),
                new Step(10, () -> {
                    check.shot("t11-cant-hire-chat");
                    NpcCheck.expect(minecraft.screen == null, "a Fire Mage can't hire it");
                    expectHired(false);
                    check.command("ms class set @s cleric");
                }),
                new Step(10, () -> npcs.click("Helper")),
                new Step(10, () -> {
                    check.shot("t12-cleric-hires");
                    click("1. Come with me", 0);
                }),
                new Step(10, () -> {
                    expectHired(true);
                    minecraft.setScreen(null);
                    check.command("ms class set @s fire_mage");
                }),
                new Step(10, () -> npcs.click("Helper")),
                new Step(10, () -> {
                    check.shot("t13-send-home");
                    click("2. You can go home now", 0);
                }),
                new Step(10, () -> {
                    expectHired(false);
                    minecraft.setScreen(null);
                    check.command("mobwright npc edit helper");
                }),
                // And back to everyone.
                new Step(20, () -> click("Role", 0)),
                new Step(5, () -> click("some", 0)),
                new Step(5, () -> click("For everyone", 0)),
                new Step(5, () -> click("Save", 0)),
                new Step(15, () -> {
                    check.onServer(level -> NpcCheck.expect(((Role.Follower) Mobs.npcs().get("helper").role()).needs().isEmpty(), "everyone can hire it again"));
                    click("all", 0);
                }),
                // Typing instead of choosing, when there's nothing yet.
                new Step(5, () -> {
                    var boxes = minecraft.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
                    boxes.get(2).setValue("1");
                    check.shot("t14-typed");
                    click("Done", 0);
                }),
                new Step(5, () -> click("Save", 0)),
                new Step(15, () -> {
                    check.onServer(level -> NpcCheck.expect(((Role.Follower) Mobs.npcs().get("helper").role()).needs().all().size() == 1, "a typed magic level is saved"));
                    click("Close", 0);
                }),
                new Step(5, () -> npcs.click("Helper")),
                new Step(10, () -> {
                    NpcCheck.expect(!buttons("1. Come with me").isEmpty(), "a Fire Mage with magic level 1 can hire it now");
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
