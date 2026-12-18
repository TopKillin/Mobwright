package com.example.mobwright.visualcheck;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.visualcheck.NpcCheck.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** A spawner with a warning brings a chief with a level, on a mount, with a pack. Then its leash brings it back. */
final class SpawningCheck {
    private static final Vec3 SPAWNER = new Vec3(0.5, -60, 10.5);
    private final VisualCheck check;
    private final Minecraft minecraft;

    SpawningCheck(VisualCheck check, Minecraft minecraft) {
        this.check = check;
        this.minecraft = minecraft;
    }

    private static void write(String folder, String text) {
        try {
            Path file = MobwrightMod.folder().resolve(folder).resolve("visual_spawning.yml");
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static List<Mob> all(ServerLevel level, String id) {
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(SPAWNER, 120, 40, 120), mob -> Mobs.is(mob, id));
    }

    /** Returns the tick at which it's done. */
    int addSteps(int tick) {
        Step[] steps = {
                new Step(0, () -> {
                    write("mobs", """
                            vc_chief:
                              base: zombie
                              name: "&7[Lv {level}] &cGoblin Chief"
                              fire-proof: true
                              despawn: false
                              health: 20
                              per-level: { health: 10, scale: 5% }
                              rides: skeleton_horse
                              followers: { mob: vc_goblin, amount: 3 }
                            vc_goblin:
                              base: zombie
                              baby: true
                              name: "&7[Lv {level}] &aGoblin"
                              fire-proof: true
                            """);
                    write("spawners", """
                            vc_portal:
                              mob: vc_chief
                              every: 1
                              level: 4
                              leash: 8
                              leash-heal: true
                              effects:
                                particles: { id: portal, amount: 80 }
                                sound: entity.evoker.prepare_summon
                                message: "&5Something comes through the portal..."
                                warning: 2
                            """);
                    for (String command : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 3000",
                            "weather clear", "gamemode creative @a", "kill @e[type=!player]", "tp @a 0.5 -60 0.5 0 15", "mobwright reload"}) {
                        check.command(command);
                    }
                }),
                new Step(20, () -> check.command("execute positioned 0.5 -60 10.5 run mobwright spawner place vc_portal")),
                new Step(25, () -> {
                    check.shot("s1-warning");
                    check.onServer(level -> NpcCheck.expect(all(level, "vc_chief").isEmpty(), "nothing comes during the warning"));
                }),
                new Step(40, () -> {
                    check.shot("s2-chief-and-pack");
                    check.onServer(level -> {
                        List<Mob> chiefs = all(level, "vc_chief");
                        NpcCheck.expect(chiefs.size() == 1, "one chief came: " + chiefs.size());
                        if (chiefs.isEmpty()) return;
                        Mob chief = chiefs.getFirst();
                        NpcCheck.expect(Mobs.dataOf(chief).level() == 4, "the spawner made it level 4");
                        NpcCheck.expect(chief.getMaxHealth() == 50, "level 4 has 20 + 3 x 10 health: " + chief.getMaxHealth());
                        NpcCheck.expect(chief.getCustomName().getString().equals("[Lv 4] Goblin Chief"), "its name shows the level: " + chief.getCustomName().getString());
                        NpcCheck.expect(chief.getVehicle() instanceof SkeletonHorse, "it rides a skeleton horse");
                        List<Mob> goblins = all(level, "vc_goblin");
                        NpcCheck.expect(goblins.size() == 3 && goblins.stream().allMatch(goblin -> Minions.masterOf(goblin) == chief),
                                "three goblins follow it: " + goblins.size());
                        NpcCheck.expect(goblins.stream().allMatch(goblin -> Mobs.dataOf(goblin).level() == 4), "followers have the spawner's level too");
                    });
                }),
                new Step(5, () -> check.onServer(level -> {
                    Entity horse = all(level, "vc_chief").getFirst().getRootVehicle();
                    horse.teleportTo(SPAWNER.x + 40, SPAWNER.y, SPAWNER.z);
                })),
                new Step(30, () -> {
                    check.shot("s3-leashed-back");
                    check.onServer(level -> {
                        Mob chief = all(level, "vc_chief").getFirst();
                        NpcCheck.expect(chief.position().distanceTo(SPAWNER) < 8, "the leash put it back: " + chief.position());
                    });
                }),
                new Step(10, () -> {
                    check.command("execute positioned 0.5 -60 10.5 run mobwright spawner remove");
                    check.command("kill @e[type=!player]");
                }),
        };
        for (Step step : steps) {
            tick += step.pause();
            check.at(tick, step.work());
        }
        return tick + 10;
    }
}
