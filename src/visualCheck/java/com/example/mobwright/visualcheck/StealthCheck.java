package com.example.mobwright.visualcheck;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.stealth.Awareness;
import com.example.mobwright.stealth.Stealth;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** A guard at night: it doesn't see the player far away, hears a noise, comes to look, spots them, and loses them again. */
final class StealthCheck {
    private final VisualCheck check;
    private final Minecraft minecraft;
    private volatile Mob guard;

    StealthCheck(VisualCheck check, Minecraft minecraft) {
        this.check = check;
        this.minecraft = minecraft;
    }

    private void expect(Awareness.State wanted) {
        check.onServer(level -> NpcCheck.expect(Stealth.awarenessOf(guard).state() == wanted,
                "the guard is " + wanted + ": " + Stealth.awarenessOf(guard).state()));
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    try {
                        Path file = com.example.mobwright.MobwrightMod.folder().resolve("mobs/visual_stealth.yml");
                        Files.createDirectories(file.getParent());
                        Files.writeString(file, """
                                vc_guard:
                                  base: zombie
                                  name: "Guard"
                                  fire-proof: true
                                  despawn: false
                                  equipment: { hand: iron_sword, head: iron_helmet }
                                  senses: { search: 4 }
                                """);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 18000",
                            "weather clear", "gamemode survival @a", "effect give @a resistance 120 255 true", "kill @e[type=!player]",
                            "tp @a 0.5 -60 0.5 0 10", "mobwright reload"}) {
                        check.command(command);
                    }
                }),
                new Step(20, () -> check.onServer(level -> guard = Mobs.spawnAny(level, "vc_guard", new Vec3(0.5, -60, 14.5), 180))),
                new Step(40, () -> {
                    check.shot("t1-too-far-in-the-dark");
                    expect(Awareness.State.CALM);
                }),
                new Step(5, () -> check.onServer((ServerLevel level) ->
                        level.gameEvent(level.players().getFirst(), GameEvent.BLOCK_DESTROY, new Vec3(0.5, -60, 4.5)))),
                new Step(10, () -> {
                    check.shot("t2-heard-something");
                    expect(Awareness.State.SUSPICIOUS);
                }),
                new Step(60, () -> check.shot("t3a-nearly")),
                new Step(60, () -> {
                    check.shot("t3-spotted");
                    expect(Awareness.State.ALERT);
                    check.onServer(level -> NpcCheck.expect(guard.getTarget() == level.players().getFirst(), "it attacks the player"));
                }),
                new Step(5, () -> check.onServer(level -> Stealth.hide(level.players().getFirst(), 200))),
                new Step(10, () -> {
                    check.shot("t4-searching");
                    expect(Awareness.State.SEARCHING);
                }),
                new Step(120, () -> {
                    check.shot("t5-gave-up");
                    expect(Awareness.State.CALM);
                }),
                new Step(5, () -> {
                    check.command("kill @e[type=!player]");
                    check.command("effect clear @a");
                    check.command("time set 3000");
                }),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
