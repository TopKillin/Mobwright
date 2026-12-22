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
              {"id":1,"type":"projectile","x":1,"y":0,"values":{"who":"anyone","speed":"8","carry":"model","shape":"ember_orb","model":"1.5","glow":"yes","spin":"roll","spinspeed":"180"}},
              {"id":2,"type":"damage","x":2,"y":0}],
             "links":[[0,1],[1,2]]}
            """;

    private final VisualCheck check;
    private final NpcCheck npcs;
    private final Minecraft minecraft;
    private volatile Mob mob;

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
                new Step(5, () -> npcs.press("hurt: cast-spell")),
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
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
