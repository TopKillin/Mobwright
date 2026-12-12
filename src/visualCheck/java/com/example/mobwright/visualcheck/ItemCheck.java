package com.example.mobwright.visualcheck;

import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Custom items in a player's hands, rewards, and mobs that appear by themselves. */
final class ItemCheck {
    private final VisualCheck check;
    private final Minecraft minecraft;
    private volatile Mob mob;

    ItemCheck(VisualCheck check, Minecraft minecraft) {
        this.check = check;
        this.minecraft = minecraft;
    }

    private void use() { minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND); }

    private void expect(String what, java.util.function.Predicate<ServerPlayer> test) {
        check.onServer(level -> NpcCheck.expect(test.test(level.getServer().getPlayerList().getPlayers().getFirst()), what));
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000",
                            "weather clear", "gamemode survival @a", "clear @a", "effect clear @a", "kill @e[type=!player]", "tp @a 0.5 -60 0.5 0 5", "mobwright reload",
                            "mobwright item give @s ember_blade", "mobwright item give @s ember_core 3", "mobwright item give @s brood_boots",
                            "mobwright item give @s wolf_whistle 2", "mobwright item give @s hunters_stew"}) {
                        check.command(command);
                    }
                }),
                new Step(20, () -> { // later, or the kill command gets it too
                    check.onServer(level -> {
                        mob = Mobs.spawnAny(level, "cow", new Vec3(0.5, -60, 8.5), 180);
                        mob.setNoAi(true);
                        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
                        mob.setHealth(100);
                    });
                }),
                new Step(40, () -> check.command("tp @a 0.5 -60 0.5 0 8")),
                new Step(10, this::use),
                new Step(5, () -> check.shot("50-fire-from-the-blade")),
                new Step(15, () -> {
                    expect("the blade's fire hits the cow", player -> mob.getHealth() < 100);
                    use();
                }),
                new Step(3, () -> check.shot("51-cooldown")),

                new Step(5, () -> minecraft.setScreen(new InventoryScreen(minecraft.player))),
                new Step(5, () -> check.shot("52-inventory")),
                new Step(5, () -> minecraft.setScreen(null)),

                new Step(5, () -> minecraft.player.getInventory().selected = 3),
                new Step(5, () -> check.onServer(level -> level.players().getFirst().setLastHurtMob(mob))),
                new Step(5, this::use),
                new Step(10, () -> {
                    check.shot("53-wolf");
                    expect("a wolf comes and helps", player -> Minions.of(player).size() == 1 && Minions.of(player).getFirst().getTarget() == mob);
                    expect("the whistle is used up", player -> player.getInventory().getItem(3).isEmpty() && player.getInventory().getItem(4).getCount() == 1);
                }),
                new Step(80, () -> check.shot("54-wolf-fights")),

                new Step(5, () -> minecraft.player.getInventory().selected = 5),
                new Step(5, () -> minecraft.options.keyUse.setDown(true)),
                new Step(50, () -> {
                    minecraft.options.keyUse.setDown(false);
                    check.shot("55-stew-eaten");
                    expect("the stew makes strong", player -> player.hasEffect(MobEffects.DAMAGE_BOOST));
                }),

                // The brute's drops, only for whoever fought it.
                new Step(5, () -> check.command("kill @e[type=!player]")),
                new Step(30, () -> {
                    check.onServer(level -> {
                        mob = Mobs.spawnAny(level, "ember_brute", new Vec3(0.5, -60, 7.5), 180);
                        mob.setNoAi(true);
                    });
                }),
                new Step(20, () -> check.onServer(level -> mob.hurt(level.damageSources().playerAttack(level.players().getFirst()), 1000))),
                new Step(30, () -> check.shot("56-rewards-chat")),

                // Mobs that come by themselves: new ones by day, and all monsters replaced at night.
                new Step(5, () -> {
                    NpcCheck.write("natural-spawns/examples.yml", """
                            cows: { mob: grumpy_cow, every: 1, max-nearby: 3 }
                            """);
                    for (String command : new String[]{"kill @e[type=!player]", "gamemode creative @a", "gamerule doMobSpawning true", "mobwright reload", "mobwright spawning"}) {
                        check.command(command);
                    }
                }),
                new Step(10, () -> check.shot("57-rules-chat")),
                new Step(200, () -> check.onServer(level -> {
                    int cows = count(level, "grumpy_cow", 70);
                    NpcCheck.expect(cows >= 1 && cows <= 6, "cows come by themselves: " + cows);
                })),
                new Step(5, () -> {
                    NpcCheck.write("natural-spawns/examples.yml", """
                            night: { mob: frost_archer, replaces: [zombie, skeleton, spider, creeper, zombie_villager] }
                            animals: { mob: grumpy_cow, replaces: [cow, pig, sheep] }
                            """);
                    check.command("time set 18000");
                    check.command("mobwright reload");
                    // Not with /kill: that makes more and more small slimes, until there's no room for other monsters.
                    check.onServer(level -> {
                        List<net.minecraft.world.entity.Entity> all = new java.util.ArrayList<>();
                        level.getAllEntities().forEach(all::add);
                        all.stream().filter(each -> !(each instanceof ServerPlayer)).forEach(net.minecraft.world.entity.Entity::discard);
                    });
                }),
                new Step(400, () -> {
                    check.onServer(level -> {
                        int archers = count(level, "frost_archer", 128);
                        java.util.Map<String, Integer> all = new java.util.TreeMap<>();
                        level.getAllEntities().forEach(each -> all.merge(each.getType().toShortString(), 1, Integer::sum));
                        org.slf4j.LoggerFactory.getLogger(ItemCheck.class).info("VISUAL CHECK: in the world: {}, night: {}, darker by {}", all, level.isNight(), level.getSkyDarken());
                        int normal = count(level, "zombie", 128) + count(level, "spider", 128) + count(level, "creeper", 128);
                        NpcCheck.expect(archers > 0 && normal == 0, "monsters are replaced: " + archers + " archers, " + normal + " others");
                    });
                    check.command("time set 3000");
                    check.command("execute in visual_check:normal run tp @a 800 160 800");
                }),
                // New land is made here, with animals on it.
                new Step(600, () -> check.onServer(overworld -> {
                    ServerPlayer player = overworld.getServer().getPlayerList().getPlayers().getFirst();
                    ServerLevel level = player.serverLevel();
                    int ours = count(level, player.position(), "grumpy_cow", 200);
                    List<? extends Mob> others = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, player.getBoundingBox().inflate(200),
                            each -> Mobs.dataOf(each) == null && (each instanceof Cow || each instanceof Pig || each instanceof Sheep));
                    NpcCheck.expect(ours > 0 && others.isEmpty(), "animals of new land are replaced: " + ours + " ours, " + others.size() + " others");
                })),
                new Step(5, () -> check.shot("58-new-land")),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }

    private static int count(ServerLevel level, String id, double blocks) { return count(level, level.players().getFirst().position(), id, blocks); }

    private static int count(ServerLevel level, Vec3 center, String id, double blocks) { return Mobs.countNearby(level, id, center, blocks); }
}
