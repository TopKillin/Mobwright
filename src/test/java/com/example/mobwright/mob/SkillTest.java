package com.example.mobwright.mob;

import net.minecraft.world.phys.AABB;
import com.example.mobwright.effect.EffectLook;
import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.ModAttachments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** The bigger building blocks: shared skills, projectiles, auras, phases, signals, minions, threat and own behaviour. */
@ExtendWith(EphemeralTestServerProvider.class)
class SkillTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.run(level -> {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(x, z, true);
        });
        game.ticks(5);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private void load(String mobs) throws Exception { load(mobs, ""); }

    private void load(String mobs, String skills) throws Exception {
        Files.createDirectories(folder.resolve("skills"));
        Files.writeString(folder.resolve("skills/test.yml"), skills);
        assertEquals(List.of(), game.load(mobs).problems());
    }

    private Mob spawn(String id, Vec3 spot, boolean thinks) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, spot, 0);
            assertNotNull(mob, id);
            mob.setNoAi(!thinks);
            return mob;
        });
    }

    private Mob spawn(String id) { return spawn(id, SPOT, false); }

    private void hit(LivingEntity victim, LivingEntity attacker, float amount) {
        game.run(level -> {
            victim.invulnerableTime = 0;
            DamageSource source = attacker instanceof ServerPlayer player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(attacker);
            victim.hurt(source, amount);
        });
    }

    private void waitUntil(String what, int ticks, BooleanSupplier done) {
        for (int i = 0; i < ticks; i += 2) {
            if (game.call(level -> done.getAsBoolean())) return;
            game.ticks(2);
        }
        fail("didn't happen in " + ticks + " ticks: " + what);
    }

    @Test
    void sharedSkillsCanBeUsedByAnyMob() throws Exception {
        load("""
                user:
                  base: zombie
                  skills:
                    - { when: hurt, target: { mobs-within: 8 }, do: [ skill: zap ] }
                    - { when: spawn, do: [ random-skill: [zap_self, zap_self] ] }
                """, """
                zap:
                  cooldown: 60
                  do: [ effect: glowing ]
                zap_self:
                  target: self
                  do: [ effect: speed, skill: endless ]
                endless:
                  do: [ heal: 1, skill: endless ]
                """);
        Mob user = spawn("user");
        Mob one = spawn("minecraft:pig", SPOT.add(2, 0, 0), false);
        Mob two = spawn("minecraft:pig", SPOT.add(-2, 0, 0), false);
        game.ticks(3);
        assertTrue(user.hasEffect(MobEffects.MOVEMENT_SPEED), "its own target, and a skill that uses itself doesn't hang the game");
        hit(user, one, 1);
        game.ticks(3);
        assertTrue(one.hasEffect(MobEffects.GLOWING) && two.hasEffect(MobEffects.GLOWING), "the cooldown doesn't stop it halfway the targets");
        game.run(level -> one.removeAllEffects());
        hit(user, one, 1);
        game.ticks(3);
        assertFalse(one.hasEffect(MobEffects.GLOWING), "the shared cooldown works");
    }

    private List<EffectEntity> effects() {
        return game.<List<EffectEntity>>call(level -> level.getEntitiesOfClass(EffectEntity.class, AABB.ofSize(SPOT, 60, 40, 60)));
    }

    @Test
    void aProjectileCanBeAnItemThatFliesAlong() throws Exception {
        load("""
                thrower:
                  base: zombie
                  skills:
                    - when: hurt
                      target: attacker
                      do: [ projectile: { item: iron_axe, spin: 720, speed: 10, hit: [ damage: 2 ] } ]
                """);
        Mob thrower = spawn("thrower");
        Mob pig = spawn("minecraft:pig", SPOT.add(0, 0, 8), false);
        hit(thrower, pig, 1);
        game.ticks(1);
        assertEquals(1, effects().size());
        EffectEntity axe = effects().getFirst();
        assertTrue(axe.look().item().is(Items.IRON_AXE));
        assertEquals(EffectLook.Around.SIDE, axe.look().around());
        double start = axe.getZ();
        waitUntil("it flies", 20, () -> axe.getZ() > start + 1);
        waitUntil("the hit", 40, () -> pig.getHealth() < 10);
        waitUntil("the axe is gone", 20, axe::isRemoved);
        assertFalse(game.<Boolean>call(level -> axe.shouldBeSaved()), "it isn't kept in the world");

        hit(thrower, pig, 1);
        game.ticks(1);
        EffectEntity second = effects().getFirst();
        game.run(level -> thrower.discard());
        waitUntil("no axe is left behind if the thrower disappears", 20, second::isRemoved);
    }

    @Test
    void showModelStaysForAWhileAndCanFollow() throws Exception {
        load("""
                shower:
                  base: zombie
                  skills:
                    - when: hurt
                      target: attacker
                      do:
                        - show-model: { item: magma_block, seconds: 1 }
                        - show-model: { item: amethyst_shard, seconds: 60, height: 2, follow: true }
                """);
        Mob shower = spawn("shower");
        Mob pig = spawn("minecraft:pig", SPOT.add(0, 0, 4), false);
        hit(shower, pig, 1);
        game.ticks(1);
        List<EffectEntity> shown = effects();
        assertEquals(2, shown.size());
        game.run(level -> pig.teleportTo(SPOT.x + 3, SPOT.y, SPOT.z));
        EffectEntity block = shown.stream().filter(effect -> effect.look().item().is(Items.MAGMA_BLOCK)).findFirst().orElseThrow();
        waitUntil("the block is gone", 60, block::isRemoved);
        assertEquals(1, effects().size());
        EffectEntity shard = effects().getFirst();
        assertEquals(pig.position().add(0, 2, 0), shard.position());
        game.run(level -> pig.discard());
        waitUntil("it goes with the one it follows", 20, shard::isRemoved);
    }

    @Test
    void mistakesInModelEffectsAreExplained() throws Exception {
        assertEffectProblem("projectile: { particle: flame, spin: 90, hit: [ damage: 1 ] }", "only works together with 'model:' or 'item:'");
        assertEffectProblem("projectile: { hit: [ damage: 1 ] }", "particle");
        assertEffectProblem("show-model: { seconds: 3 }", "what should it show?");
        assertEffectProblem("show-model: { model: nothing_here }", "there is no nothing_here.geo.json");
        assertEffectProblem("show-model: { item: stone, spin-around: sid }", "Did you mean 'side'?");
        assertEffectProblem("show-model: { item: stone, animation: rise }", "only a model can have an animation");
    }

    private void assertEffectProblem(String action, String message) throws Exception {
        var problems = game.load("imp:\n  base: zombie\n  skills:\n    - when: hurt\n      target: self\n      do: [ " + action + " ]\n").problems();
        assertTrue(problems.stream().anyMatch(problem -> problem.toString().contains(message)), problems.toString());
    }

    @Test
    void projectilesHitTheFirstOneAndStopAtWalls() throws Exception {
        load("""
                shooter:
                  base: zombie
                  skills:
                    - when: hurt
                      target: attacker
                      do:
                        - projectile:
                            particle: flame
                            speed: 20
                            hit: [ effect: glowing, damage: 2 ]
                            end: [ summon: { mob: chicken, radius: 0 } ]
                """);
        Mob shooter = spawn("shooter");
        Mob near = spawn("minecraft:pig", SPOT.add(0, 0, 4), false);
        Mob far = spawn("minecraft:pig", SPOT.add(0, 0, 8), false);
        hit(shooter, far, 1);
        waitUntil("the hit", 40, () -> near.hasEffect(MobEffects.GLOWING));
        game.ticks(15);
        assertEquals(8, near.getHealth());
        assertFalse(far.hasEffect(MobEffects.GLOWING), "it flew through the first pig");
        assertEquals(1, (int) game.<Integer>call(level -> Mobs.countNearby(level, "minecraft:chicken", SPOT.add(0, 0, 4), 3)), "end happens where it hit");

        game.run(level -> {
            near.discard();
            for (int y = 0; y < 4; y++) for (int x = -2; x <= 2; x++) level.setBlockAndUpdate(net.minecraft.core.BlockPos.containing(SPOT.add(x, y, 3)), Blocks.STONE.defaultBlockState());
        });
        hit(shooter, far, 1);
        game.ticks(20);
        game.run(level -> {
            for (int y = 0; y < 4; y++) for (int x = -2; x <= 2; x++) level.removeBlock(net.minecraft.core.BlockPos.containing(SPOT.add(x, y, 3)), false);
        });
        assertFalse(far.hasEffect(MobEffects.GLOWING), "it flew through a wall");
    }

    @Test
    void aurasRepeatAndEnd() throws Exception {
        load("""
                cursed:
                  base: zombie
                  skills:
                    - when: hurt
                      target: attacker
                      do:
                        - aura: { seconds: 2, every: 0.5, do: [ damage: 1 ], end: [ effect: glowing ] }
                """);
        Mob cursed = spawn("cursed");
        Mob pig = spawn("minecraft:pig", SPOT.add(2, 0, 0), false);
        game.run(level -> { // two hits at the same moment: it starts over and doesn't count double
            for (int i = 0; i < 2; i++) {
                cursed.invulnerableTime = 0;
                cursed.hurt(level.damageSources().mobAttack(pig), 1);
            }
        });
        waitUntil("the end", 100, () -> pig.hasEffect(MobEffects.GLOWING));
        game.ticks(20);
        assertEquals(6, pig.getHealth(), 0.01, "4 times in 2 seconds");
    }

    @Test
    void phasesAndOneTimeSkillsSurviveSaving() throws Exception {
        load("""
                boss:
                  base: zombie
                  health: 40
                  skills:
                    - { when: hurt, if: { health-below: 50% }, once: true, do: [ phase: angry, heal: 1, stats: { speed: 0.4 }, equip: { head: iron_helmet } ], target: self }
                    - { when: hurt, if: { phase: angry }, target: self, do: [ effect: glowing ] }
                    - { when: hurt, if: { not: { phase: angry } }, target: self, do: [ effect: luck ] }
                """);
        Mob boss = spawn("boss");
        Mob pig = spawn("minecraft:pig", SPOT.add(2, 0, 0), false);
        hit(boss, pig, 5);
        game.ticks(3);
        assertTrue(boss.hasEffect(MobEffects.LUCK));
        assertFalse(boss.hasEffect(MobEffects.GLOWING));
        hit(boss, pig, 25);
        game.ticks(3);
        float afterHeal = boss.getHealth();
        assertEquals(0.4, boss.getAttributeBaseValue(Attributes.MOVEMENT_SPEED));
        assertTrue(boss.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET));

        Mob loaded = game.call(level -> {
            CompoundTag tag = new CompoundTag();
            assertTrue(boss.save(tag));
            boss.discard();
            Mob copy = (Mob) EntityType.create(tag, level).orElseThrow();
            copy.removeAllEffects();
            level.addFreshEntity(copy);
            return copy;
        });
        assertEquals("angry", Mobs.dataOf(loaded).phase());
        hit(loaded, pig, 0.5f);
        game.ticks(3);
        assertTrue(loaded.hasEffect(MobEffects.GLOWING));
        assertTrue(loaded.getHealth() < afterHeal, "the one-time skill healed it again");
    }

    @Test
    void mobsFromOlderWorldsStillLoad() {
        MobData old = MobData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, net.minecraft.nbt.StringTag.valueOf("goblin")).getOrThrow();
        assertEquals("goblin", old.id());
        assertEquals(MobData.FIRST_PHASE, old.phase());
    }

    @Test
    void minionsSignalsAndMasters() throws Exception {
        load("""
                chief:
                  base: zombie
                  skills:
                    - { when: spawn, do: [ summon: { mob: helper, amount: 3 } ] }
                    - { when: hurt, do: [ signal: charge ] }
                    - { when: death, target: minions, do: [ vanish: true ] }
                helper:
                  base: zombie
                  skills:
                    - { when: signal, signal: charge, target: self, do: [ effect: speed ] }
                    - { when: signal, signal: other, target: self, do: [ effect: luck ] }
                """);
        Mob chief = spawn("chief");
        game.ticks(3);
        List<Mob> helpers = game.call(level -> Minions.of(chief));
        assertEquals(3, helpers.size());
        assertSame(chief, game.call(level -> Minions.masterOf(helpers.getFirst())));
        game.run(level -> {
            helpers.getFirst().setTarget(chief);
            assertNull(helpers.getFirst().getTarget(), "minions don't attack their master");
        });
        Mob pig = spawn("minecraft:pig", SPOT.add(2, 0, 0), false);
        hit(chief, pig, 1);
        game.ticks(3);
        assertTrue(helpers.stream().allMatch(helper -> helper.hasEffect(MobEffects.MOVEMENT_SPEED)));
        assertTrue(helpers.stream().noneMatch(helper -> helper.hasEffect(MobEffects.LUCK)));
        hit(chief, pig, 1000);
        game.ticks(4);
        assertTrue(helpers.stream().allMatch(Entity::isRemoved));
    }

    @Test
    void targetsAndPlaces() throws Exception {
        load("""
                caller:
                  base: zombie
                  skills:
                    - { when: signal, signal: go, target: { mobs-within: 10, limit: 1, pick: farthest }, do: [ effect: glowing ] }
                    - { when: signal, signal: go, target: { in-front: 10 }, do: [ effect: luck ] }
                    - { when: signal, signal: go, target: { ring: 4, amount: 4 }, do: [ summon: { mob: chicken, radius: 0, max-nearby: 50 }, heal: 5 ] }
                    - { when: signal, signal: go, target: { mobs-within: 10, limit: 1 }, do: [ teleport: behind ] }
                """);
        Mob caller = spawn("caller"); // looks south
        Mob front = spawn("minecraft:pig", SPOT.add(0, 0, 3), false);
        Mob back = spawn("minecraft:pig", SPOT.add(0, 0, -6), false);
        game.run(level -> com.example.mobwright.skill.SkillRunner.signal(caller, "go", back));
        game.ticks(3);
        assertTrue(back.hasEffect(MobEffects.GLOWING));
        assertFalse(front.hasEffect(MobEffects.GLOWING));
        assertTrue(front.hasEffect(MobEffects.LUCK));
        assertFalse(back.hasEffect(MobEffects.LUCK));
        assertEquals(4, (int) game.<Integer>call(level -> Mobs.countNearby(level, "minecraft:chicken", SPOT, 6)));
        assertTrue(caller.position().distanceTo(front.position()) < 2.5, "teleported to " + caller.position());
    }

    @Test
    void attacksWhoeverIsTheBiggestThreat() throws Exception {
        load("""
                boss:
                  base: zombie
                  health: 500
                  threat: true
                  skills:
                    - { when: fight, target: self, do: [ effect: luck ] }
                    - { when: calm, target: self, do: [ effect: glowing ] }
                    - { when: hurt, if: { health-below: 400 }, once: true, target: attacker, do: [ threat: 1000 ] }
                """);
        Mob boss = spawn("boss", SPOT, true);
        Mob weak = spawn("minecraft:iron_golem", SPOT.add(6, 0, 0), false);
        Mob strong = spawn("minecraft:iron_golem", SPOT.add(-6, 0, 0), false);
        hit(boss, weak, 5);
        waitUntil("fights the first one", 40, () -> boss.getTarget() == weak);
        waitUntil("the fight skill", 10, () -> boss.hasEffect(MobEffects.LUCK));
        hit(boss, strong, 50);
        waitUntil("changes its mind", 40, () -> boss.getTarget() == strong);
        hit(boss, weak, 60); // drops below 400
        waitUntil("the threat action", 40, () -> boss.getTarget() == weak);
        game.run(level -> {
            weak.discard();
            strong.discard();
        });
        waitUntil("calms down", 80, () -> boss.hasEffect(MobEffects.GLOWING));
    }

    /** Like Mine Mine no Mi: takes the health away itself, and then says that the hit did 0 damage. */
    private static void otherModDoesTheDamage(LivingDamageEvent.Pre event) {
        event.getEntity().setHealth(event.getEntity().getHealth() - event.getNewDamage());
        event.setNewDamage(0);
    }

    @Test
    void noticesHitsThatAnotherModWorksOut() throws Exception {
        load("""
                fighter:
                  base: zombie
                  health: 100
                  skills:
                    - { when: hurt, target: attacker, do: [ effect: glowing ] }
                    - { when: attack, target: target, do: [ effect: luck ] }
                """);
        Mob fighter = spawn("fighter");
        Mob golem = spawn("minecraft:iron_golem", SPOT.add(3, 0, 0), false);
        Consumer<LivingDamageEvent.Pre> otherMod = SkillTest::otherModDoesTheDamage;
        Consumer<LivingDamageEvent.Pre> noDamage = event -> event.setNewDamage(0);
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Pre.class, noDamage);
        try {
            hit(fighter, golem, 10);
            hit(golem, fighter, 10);
            game.ticks(3);
            assertFalse(golem.hasEffect(MobEffects.GLOWING) || golem.hasEffect(MobEffects.LUCK), "a hit that really does nothing doesn't count");
            assertNull(Threat.top(fighter));
        } finally {
            NeoForge.EVENT_BUS.unregister(noDamage);
        }
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Pre.class, otherMod);
        try {
            hit(fighter, golem, 10);
            assertTrue(fighter.getHealth() < 100);
            assertSame(golem, Threat.top(fighter));
            hit(golem, fighter, 10);
            game.ticks(3);
            assertTrue(golem.hasEffect(MobEffects.GLOWING), "when: hurt");
            assertTrue(golem.hasEffect(MobEffects.LUCK), "when: attack");
        } finally {
            NeoForge.EVENT_BUS.unregister(otherMod);
        }
    }

    @Test
    void baseKeepsWhatTheNormalMobDoes() throws Exception {
        load("plain: { base: zombie }");
        Mob mob = spawn("plain");
        List<String> normalGoals = new java.util.ArrayList<>(goals(mob.goalSelector));
        List<String> normalTargets = goals(mob.targetSelector);

        load("plain: { base: zombie, goals: [ leap: 0.5, base, look-around ], targets: [ base, animals ] }");
        List<String> more = goals(mob.goalSelector);
        assertEquals("LeapAtTargetGoal", more.getFirst());
        assertEquals("RandomLookAroundGoal", more.getLast());
        assertEquals(normalGoals, more.subList(1, more.size() - 1));
        assertEquals(normalTargets.size() + 1, goals(mob.targetSelector).size());
        assertTrue(goals(mob.targetSelector).containsAll(normalTargets));

        // Changing the file doesn't lose the normal ones, and nothing is there twice.
        load("plain: { base: zombie, goals: [ swim ], targets: [] }");
        assertEquals(List.of("FloatGoal"), goals(mob.goalSelector));
        assertEquals(List.of(), goals(mob.targetSelector));
        // Some mobs get more goals later. They have to stay out, but can come back with the others.
        game.run(level -> mob.goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.RandomLookAroundGoal(mob)));
        game.ticks(2);
        assertEquals(List.of("FloatGoal"), goals(mob.goalSelector));
        load("plain: { base: zombie, goals: [ base ] }");
        assertEquals(normalGoals.size() + 1, goals(mob.goalSelector).size());
        game.run(level -> mob.goalSelector.removeAllGoals(goal -> goal.getClass() == net.minecraft.world.entity.ai.goal.RandomLookAroundGoal.class));
        normalGoals.remove("RandomLookAroundGoal");
        assertEquals(normalGoals, goals(mob.goalSelector));
        assertEquals(normalTargets, goals(mob.targetSelector));
        load("plain: { base: zombie }");
        assertEquals(normalGoals, goals(mob.goalSelector));
        assertEquals(normalTargets, goals(mob.targetSelector));
        assertProblem("goals: [ base, swim, base ]", "once");
    }

    /** The names of a mob's goals, the most important first. */
    private static List<String> goals(net.minecraft.world.entity.ai.goal.GoalSelector selector) {
        return selector.getAvailableGoals().stream().sorted(java.util.Comparator.comparingInt(net.minecraft.world.entity.ai.goal.WrappedGoal::getPriority)
                .thenComparing(goal -> goal.getGoal().getClass().getName())).map(goal -> goal.getGoal().getClass().getSimpleName()).toList();
    }

    @Test
    void ownGoalsReplaceTheNormalOnes() throws Exception {
        load("""
                angry_cow:
                  base: cow
                  damage: 6
                  goals: [ swim, melee: 1.5 ]
                  targets: [ mobs: [sheep] ]
                calm_zombie:
                  base: zombie
                  goals: []
                  targets: []
                """);
        Mob cow = spawn("angry_cow", SPOT, true);
        Mob sheep = spawn("minecraft:sheep", SPOT.add(4, 0, 0), false);
        waitUntil("the cow attacks", 200, () -> sheep.getHealth() < sheep.getMaxHealth());
        assertEquals(2, sheep.getHealth(), 0.01);
        assertSame(sheep, cow.getTarget());

        Mob zombie = spawn("calm_zombie", SPOT.add(0, 0, 4), true);
        ServerPlayer player = game.addPlayer(SPOT.add(0, 0, 6));
        Vec3 before = zombie.position();
        game.ticks(60);
        assertNull(zombie.getTarget());
        assertTrue(zombie.position().distanceTo(before) < 0.1);
        assertFalse(player.isDeadOrDying());

        // After a reload the same mob gets the new goals.
        load("calm_zombie:\n  base: zombie\n  targets: [ players ]\n");
        waitUntil("the reload changed it", 80, () -> zombie.getTarget() == player);
    }

    @Test
    void explainsMistakes() throws Exception {
        assertProblem("goals: [ swimm ]", "Did you mean 'swim'?");
        assertProblem("goals: [ melee: { sped: 2 } ]", "speed");
        assertProblem("skills: [ { when: signal, do: [ animation: a ] } ]", "'signal' is missing");
        assertProblem("skills: [ { when: spawn, do: [ skill: nothing ] } ]", "no skill called 'nothing'");
        assertProblem("skills: [ { when: spawn, target: { ring: 3, limit: 2, pick: best }, do: [ heal: 1 ] } ]", "pick must be one of");
        assertProblem("skills: [ { when: spawn, do: [ damage: 3 ] } ]", "Add a target");
        assertProblem("faction: nobody", "no faction called 'nobody'");
    }

    private void assertProblem(String option, String expected) throws Exception {
        String problems = game.load("a:\n  base: zombie\n  " + option + "\n").problems().toString();
        assertTrue(problems.contains(expected), problems);
    }

    @Test
    void attachmentOfAnOrdinaryMobStaysEmpty() {
        Mob pig = spawn("minecraft:pig");
        assertFalse(pig.hasData(ModAttachments.MASTER) || pig.hasData(ModAttachments.MOB));
    }
}
