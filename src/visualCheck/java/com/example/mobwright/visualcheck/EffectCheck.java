package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Models and items as projectiles and effects, and a spell from the Spell Forge: chosen in the skill editor, and cast by a mob. */
final class EffectCheck {
    private static final String FORGED = """
            {"version":1,"name":"Check Bolt","nodes":[
              {"id":0,"type":"cast","x":0,"y":0},
              {"id":1,"type":"projectile","x":1,"y":0,"values":{"who":"creatures","speed":"8","carry":"model","shape":"ember_orb","model":"1.5","glow":"yes","spin":"roll","spinspeed":"180"}},
              {"id":2,"type":"damage","x":2,"y":0}],
             "links":[[0,1],[1,2]]}
            """;

    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;
    private volatile Mob mob;
    private volatile double far;

    EffectCheck(VisualCheck check, NpcCheck npcs, Minecraft minecraft) {
        this.check = check;
        this.npcs = npcs;
        this.minecraft = minecraft;
    }

    private void spawnAndHit(String id, Vec3 where) {
        check.onServer(level -> {
            mob = Mobs.spawnAny(level, id, where, 90);
            mob.setNoAi(true);
            mob.setYRot(90);
            mob.setYHeadRot(90);
            mob.hurt(level.damageSources().playerAttack(level.players().getFirst()), 1);
        });
    }

    private void use() { minecraft.gameMode.useItem(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND); }

    /** The row of a list with this name. */
    private void choose(String name) {
        for (var child : minecraft.screen.children()) {
            if (!(child instanceof ObjectSelectionList<?> list)) continue;
            for (int i = 0; i < list.children().size(); i++) {
                if (!list.children().get(i).getNarration().getString().startsWith(name + ".")) continue;
                list.children().get(i).mouseClicked(0, 0, 0);
                return;
            }
        }
        NpcCheck.expect(false, "there is a choice called " + name);
    }

    private boolean hasText(String text) {
        return minecraft.screen != null && minecraft.screen.children().stream().anyMatch(child -> child instanceof EditBox box && box.getValue().contains(text));
    }

    private boolean inForge() { return minecraft.screen != null && minecraft.screen.getClass().getName().contains("magicspells"); }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    try {
                        Path forge = MobwrightMod.folder().resolveSibling("magicspells/forge");
                        Files.createDirectories(forge);
                        Files.writeString(forge.resolve("check_bolt.json"), FORGED);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                    StringBuilder mobs = new StringBuilder();
                    String[][] all = {{"fx_orb", "projectile: { model: ember_orb, particle: small_flame, bright: true, scale: 1.5, speed: 6, range: 9, end: [ damage: 0 ] }"},
                            {"fx_axe", "projectile: { item: iron_axe, speed: 6, range: 9, end: [ damage: 0 ] }"},
                            {"fx_block", "projectile: { item: magma_block, scale: 0.6, spin: 180, speed: 6, range: 9, end: [ damage: 0 ] }"},
                            {"fx_spikes", "show-model: { model: ice_spikes, animation: rise, seconds: 2, scale: 1.5 }"},
                            {"fx_halo", "show-model: { item: amethyst_shard, seconds: 20, height: 2.3, spin: 90, follow: true }"}};
                    for (String[] each : all) {
                        mobs.append(each[0]).append(":\n  base: zombie\n  fire-proof: true\n  skills:\n    - when: hurt\n      do: [ ").append(each[1]).append(" ]\n");
                    }
                    mobs.append("fx_caster:\n  base: zombie\n  fire-proof: true\n  skills:\n    - when: hurt\n      target: attacker\n      do: [ cast-spell: { spell: check_bolt, power: 1 } ]\n");
                    NpcCheck.write("mobs/effects.yml", mobs.toString());
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 14000", "weather clear",
                            "gamemode creative @a", "kill @e[type=!player]", "tp @a 0.5 -60 0.5 0 10", "ms reload", "mobwright reload"}) {
                        check.command(command);
                    }
                }),
                new Step(80, () -> { // the server needs a moment to catch up after the reload
                    spawnAndHit("fx_orb", new Vec3(4.5, -60, 9.5));
                    spawnAndHit("fx_axe", new Vec3(4.5, -60, 4.5));
                    spawnAndHit("fx_block", new Vec3(7.5, -60, 6.5));
                }),
                new Step(12, () -> {
                    check.shot("e1-flying");
                    check.onServer(level -> NpcCheck.expect(level.getEntitiesOfClass(EffectEntity.class, new AABB(-20, -64, -20, 20, -40, 20)).size() == 3, "three things fly"));
                }),
                new Step(6, () -> check.shot("e2-flying-on")),
                new Step(30, () -> {
                    check.onServer(level -> NpcCheck.expect(level.getEntitiesOfClass(EffectEntity.class, new AABB(-20, -64, -20, 20, -40, 20)).isEmpty(), "they're gone"));
                    check.command("kill @e[type=!player]");
                }),
                new Step(25, () -> {
                    spawnAndHit("fx_spikes", new Vec3(-1.5, -60, 4.5));
                    spawnAndHit("fx_halo", new Vec3(2.5, -60, 4.5));
                }),
                new Step(5, () -> check.shot("e3-rising")),
                new Step(15, () -> check.shot("e4-risen-and-halo")),
                new Step(40, () -> {
                    check.command("kill @e[type=!player]");
                    check.command("gamemode survival @a");
                }),
                new Step(25, () -> spawnAndHit("fx_caster", new Vec3(0.5, -60, 7.5))),
                new Step(9, () -> {
                    check.shot("e5-mob-casts-forged-spell");
                    check.onServer(level -> NpcCheck.expect(level.getEntitiesOfClass(EffectEntity.class, new AABB(-20, -64, -20, 20, -40, 20)).stream()
                            .anyMatch(effect -> effect.look().model().equals("ember_orb") && effect.look().bright()), "the forged projectile is a model"));
                }),
                new Step(26, () -> {
                    check.onServer(level -> NpcCheck.expect(level.players().getFirst().getHealth() < 20, "the forged spell hit the player: " + level.players().getFirst().getHealth()));
                    check.command("gamemode creative @a");
                    check.command("kill @e[type=!player]");
                    check.command("mobwright edit fx_caster");
                }),
                new Step(20, () -> npcs.press("Skills")),
                new Step(5, () -> npcs.press("hurt: cast check_bolt")),
                new Step(5, () -> {
                    npcs.press("What it does (1)");
                    npcs.press("v");
                }),
                new Step(5, () -> check.shot("e7-choose-spell")),
                new Step(5, () -> choose("fireball")),
                new Step(5, () -> {
                    NpcCheck.expect(hasText("spell: fireball, power: 1"), "the other spell is chosen, and the power is kept");
                    npcs.press("v");
                    choose("check_bolt");
                }),
                new Step(5, () -> npcs.press("Edit")),
                new Step(20, () -> {
                    NpcCheck.expect(inForge(), "the Spell Forge opens");
                    // Right-click the projectile, the second part of the spell, to see its options.
                    minecraft.screen.mouseClicked(147, 127, 1);
                    minecraft.screen.mouseReleased(147, 127, 1);
                }),
                new Step(5, () -> {
                    check.shot("e8-in-the-forge");
                    for (int i = 0; i < 10; i++) minecraft.screen.mouseScrolled(360, 150, 0, -1); // the options about looks are further down
                }),
                new Step(5, () -> {
                    check.shot("e8b-options");
                    npcs.press("Ember orb");
                }),
                new Step(5, () -> check.shot("e8c-choose-model")),
                new Step(5, () -> minecraft.screen.onClose()),
                new Step(15, () -> {
                    NpcCheck.expect(minecraft.screen != null && minecraft.screen.getTitle().getString().equals("Skill"), "and closing it goes back to the skill");
                    NpcCheck.expect(hasText("check_bolt"), "with everything still there");
                    npcs.press("Add action");
                    choose("projectile");
                    check.shot("e9-back-with-projectile");
                }),
                new Step(5, () -> minecraft.setScreen(null)),

                // An NPC gets a forged spell in the editor, and uses it.
                new Step(5, () -> {
                    NpcCheck.write("npcs/mage.yml", "mage:\n  name: Mage\n  role: { type: guard, damage: 0 }\n");
                    check.command("mobwright reload");
                    check.command("mobwright npc edit mage");
                }),
                new Step(20, () -> npcs.press("Skills")),
                new Step(5, () -> npcs.press("Add spell")),
                new Step(5, () -> {
                    check.shot("f1-npc-which-spell");
                    choose("check_bolt");
                }),
                new Step(5, () -> {
                    check.shot("f2-npc-when");
                    choose("timer");
                }),
                new Step(5, () -> check.shot("f3-npc-skill")),
                new Step(5, () -> npcs.press("Done")),
                new Step(5, () -> npcs.press("Save")),
                new Step(15, () -> {
                    check.shot("f4-npc-saved");
                    check.onServer(level -> NpcCheck.expect(Mobs.npcs().get("mage").skills().size() == 1, "the NPC has the spell"));
                    npcs.press("Close");
                }),
                new Step(5, () -> {
                    check.command("kill @e[type=!player]");
                    npcs.place("mage", 3.5);
                }),
                new Step(20, () -> check.onServer(level -> {
                    mob = Mobs.spawnAny(level, "husk", new Vec3(3.5, -60, 12.5), 180);
                    mob.setNoAi(true); // or it may walk out of the way
                    mob.setPersistenceRequired();
                })),
                new Step(150, () -> {
                    check.shot("f5-npc-casts");
                    check.onServer(level -> NpcCheck.expect(mob.getHealth() < 20 || !mob.isAlive(), "the NPC's spell hit the husk: " + mob.getHealth()));
                    check.command("kill @e[type=!player]");
                }),

                // The rune that's ready to use, in a normal fishing rod.
                new Step(20, () -> {
                    for (String command : new String[]{"clear @a", "gamemode survival @a", "tp @a 0.5 -60 0.5 0 5", "give @s fishing_rod", "itemwright give @s force_pull_rune"}) check.command(command);
                }),
                new Step(25, () -> check.onServer(level -> {
                    var player = level.players().getFirst();
                    player.inventoryMenu.setCarried(player.getInventory().removeItemNoUpdate(1));
                    player.inventoryMenu.clicked(36, 1, net.minecraft.world.inventory.ClickType.PICKUP, player);
                    NpcCheck.expect(player.inventoryMenu.getCarried().isEmpty(), "the rune goes in the rod");
                    mob = Mobs.spawnAny(level, "husk", new Vec3(0.5, -60, 9.5), 180);
                    mob.setCustomName(net.minecraft.network.chat.Component.literal("Caught"));
                    mob.goalSelector.removeAllGoals(goal -> true);
                    mob.targetSelector.removeAllGoals(goal -> true);
                    minecraft.execute(() -> minecraft.player.getInventory().selected = 0);
                })),
                new Step(10, () -> minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player))),
                new Step(5, () -> check.shot("f6-inventory")),
                new Step(5, () -> minecraft.setScreen(null)),
                new Step(5, () -> check.command("tp @a 0.5 -60 0.5 0 -4")),
                new Step(5, this::use),
                new Step(30, () -> {
                    check.shot("f7-hooked");
                    check.onServer(level -> {
                        var hook = level.players().getFirst().fishing;
                        far = mob.getZ();
                        NpcCheck.expect(hook != null && hook.getHookedIn() == mob, "the husk is on the hook");
                    });
                }),
                new Step(3, this::use),
                new Step(9, () -> check.shot("f8-flying-in")),
                new Step(40, () -> {
                    check.shot("f9-pulled");
                    check.onServer(level -> NpcCheck.expect(far > 8 && mob.getZ() < 4, "the husk came from " + far + " to " + mob.getZ()));
                    check.command("kill @e[type=!player]");
                }),

                // Codes in the lore of an item and in what an NPC says, with Spellwright filling in the magic.
                new Step(20, () -> {
                    try {
                        Files.writeString(MobwrightMod.folder().resolveSibling("itemwright/items/check-codes.yml"), "check_charm:\n  item: stick\n  name: Charm\n  lore: [ \"&7Life: &c%player:health:0%\", \"&7Mana: &b%player:mana:0%/%player:max-mana%\" ]\n");
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                    check.command("itemwright reload");
                    check.command("clear @a");
                }),
                new Step(5, () -> check.command("itemwright give @s check_charm")),
                new Step(30, () -> {
                    var lines = minecraft.player.getInventory().getItem(0).getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                            minecraft.player, net.minecraft.world.item.TooltipFlag.NORMAL).stream().map(net.minecraft.network.chat.Component::getString).toList();
                    NpcCheck.expect(lines.stream().anyMatch(line -> line.matches("Life: \\d+")) && lines.stream().anyMatch(line -> line.matches("Mana: \\d+/[1-9]\\d*")), "the lore is filled in: " + lines);
                    minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
                    check.onServer(level -> {
                        var player = level.players().getFirst();
                        String said = com.example.mobwright.config.Placeholders.fill("%player:mana:0%/%player:max-mana% %player:magic-level% %caster:mana%", player, player, player);
                        NpcCheck.expect(said.matches("\\d+/[1-9]\\d* [1-9]\\d* \\d+(\\.\\d+)?"), "Spellwright fills in the magic: " + said);
                    });
                }),
                new Step(5, () -> {
                    check.shot("g1-lore");
                    minecraft.setScreen(null);
                    try {
                        Files.deleteIfExists(MobwrightMod.folder().resolveSibling("itemwright/items/check-codes.yml"));
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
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
