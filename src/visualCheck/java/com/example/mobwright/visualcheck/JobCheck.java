package com.example.mobwright.visualcheck;

import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Trading, hiring, guards, the Role tab, projectiles and boss phases, with the shipped examples. */
final class JobCheck {
    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;
    private volatile Mob mob;
    private volatile Mob enemy;

    JobCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    NpcCheck.write("npcs/check_jobs.yml", "archer: { name: Archer, faction: town, equipment: { hand: bow }, role: guard }\n");
                    NpcCheck.write("mobs/check_jobs.yml", """
                            fan:
                              base: stray
                              name: Frost Fan
                              fire-proof: true   # burning in the sun would make it immune to the hit for a moment
                              skills:
                                - { when: hurt, target: attacker, do: [ skill: frost_fan ] }
                            """);
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000", "weather clear",
                            "gamemode creative @a", "clear @a", "mobwright reload"}) {
                        check.command(command);
                    }
                    clean();
                    npcs.place("baker", -2.5);
                    npcs.place("town_guard", 0.5);
                    npcs.place("sellsword", 3.5);
                }),
                new Step(60, () -> check.shot("30-village")),
                new Step(5, () -> {
                    check.command("give @s emerald 12");
                    npcs.click("Mira");
                }),
                new Step(10, () -> check.shot("31-baker-dialog")),
                new Step(5, () -> npcs.press("2. What do you sell?")),
                new Step(10, () -> {
                    NpcCheck.expect(minecraft.screen instanceof MerchantScreen, "the shop opens");
                    check.shot("32-shop");
                }),
                new Step(5, () -> {
                    ((MerchantScreen) minecraft.screen).getMenu().setSelectionHint(0);
                    ((MerchantScreen) minecraft.screen).getMenu().tryMoveItems(0);
                    minecraft.getConnection().send(new ServerboundSelectTradePacket(0));
                }),
                new Step(5, () -> minecraft.gameMode.handleInventoryMouseClick(minecraft.player.containerMenu.containerId, 2, 0,
                        ClickType.QUICK_MOVE, minecraft.player)),
                new Step(10, () -> check.shot("33-shop-bought")),
                new Step(5, () -> minecraft.player.closeContainer()),
                new Step(10, () -> check.onServer(level -> {
                    ServerPlayer player = level.players().getFirst();
                    int bread = player.getInventory().countItem(Items.BREAD);
                    int emeralds = player.getInventory().countItem(Items.EMERALD);
                    NpcCheck.expect(bread > 0 && bread / 3 + emeralds == 12, "bread and emeralds add up: " + bread + " and " + emeralds);
                })),
                new Step(5, () -> check.command("mobwright npc edit baker")),
                new Step(10, () -> npcs.press("Role")),
                new Step(5, () -> check.shot("34-role-trader")),
                new Step(5, () -> npcs.press("trader")),
                new Step(5, () -> check.shot("35-role-guard")),
                new Step(5, () -> npcs.press("guard")),
                new Step(5, () -> check.shot("36-role-follower")),
                new Step(5, () -> npcs.press("follower")),
                new Step(5, () -> npcs.press("worker")),
                new Step(5, () -> npcs.press("None")),
                new Step(5, () -> npcs.press("Close")),
                new Step(5, () -> NpcCheck.expect(minecraft.screen == null, "going through all roles changes nothing")),

                new Step(5, () -> check.command("give @s emerald 20")),
                new Step(5, () -> npcs.click("Kell")),
                new Step(10, () -> check.shot("37-hire")),
                new Step(5, () -> npcs.press("1. I could use some help (5 Emerald)")),
                new Step(5, () -> check.command("tp @a 12.5 -60 0.5 90 10")),
                new Step(100, () -> {
                    check.shot("38-follows");
                    NpcCheck.expect(minecraft.level.getEntitiesOfClass(com.example.mobwright.npc.NpcEntity.class,
                            minecraft.player.getBoundingBox().inflate(6), npc -> npc.getName().getString().equals("Kell")).size() == 1, "Kell follows");
                }),

                // A fight between the town and a bandit, seen from the side.
                new Step(5, () -> {
                    clean();
                    npcs.place("archer", -5.5);
                    npcs.place("town_guard", -3.5);
                    check.onServer(level -> enemy = Mobs.spawnAny(level, "bandit", new Vec3(5.5, -60, 6.5), 90));
                }),
                new Step(30, () -> check.shot("39-fight-1")),
                new Step(20, () -> check.shot("39-fight-2")),
                new Step(20, () -> check.shot("39-fight-3")),
                new Step(300, () -> {
                    check.onServer(level -> NpcCheck.expect(!enemy.isAlive(), "the guards win"));
                    check.shot("40-after-the-fight");
                }),

                // Three bolts at once.
                new Step(5, () -> {
                    clean();
                    check.command("gamemode survival @a");
                    check.onServer(level -> {
                        mob = Mobs.spawnAny(level, "fan", new Vec3(0.5, -60, 9.5), 180);
                        mob.setNoAi(true);
                    });
                }),
                new Step(20, () -> check.onServer(level -> mob.hurt(level.damageSources().playerAttack(level.players().getFirst()), 1))),
                new Step(7, () -> check.shot("41-frost-fan")),
                new Step(20, () -> check.onServer(level -> NpcCheck.expect(level.players().getFirst().hasEffect(
                        net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "the frost hits the player"))),

                // The boss gets angry at half health.
                new Step(5, () -> {
                    clean();
                    check.command("effect give @a resistance 60 4 true");
                    check.onServer(level -> mob = Mobs.spawnAny(level, "ember_brute", new Vec3(0.5, -60, 14.5), 180));
                }),
                new Step(40, () -> check.onServer(level -> {
                    mob.hurt(level.damageSources().playerAttack(level.players().getFirst()), mob.getMaxHealth() * 0.7f);
                })),
                new Step(15, () -> {
                    check.shot("42-angry");
                    check.onServer(level -> NpcCheck.expect(Mobs.dataOf(mob).phase().equals("angry"), "the brute gets angry"));
                }),

                // The chief calls its gang.
                new Step(5, () -> {
                    clean();
                    check.onServer(level -> mob = Mobs.spawnAny(level, "bandit_chief", new Vec3(0.5, -60, 12.5), 180));
                }),
                new Step(40, () -> {
                    check.shot("43-gang");
                    check.onServer(level -> NpcCheck.expect(Minions.of(mob).size() == 2, "the chief has two helpers"));
                }),
                new Step(5, () -> check.onServer(level -> mob.kill())),
                new Step(8, () -> check.shot("44-gang-flees")),
                new Step(5, () -> check.command("mobwright reputation")),
                new Step(5, () -> check.shot("45-reputation-chat")),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }

    private void clean() {
        check.command("kill @e[type=!player]");
        check.command("fill -10 -60 -10 12 -56 12 air");
        check.command("tp @a 0.5 -60 0.5 0 5");
    }
}
