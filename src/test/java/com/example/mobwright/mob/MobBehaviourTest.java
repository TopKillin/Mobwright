package com.example.mobwright.mob;

import com.example.mobwright.config.Placeholders;
import com.example.mobwright.ModAttachments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Spawns custom mobs in a running game and checks that they do what their file says. */
@ExtendWith(EphemeralTestServerProvider.class)
class MobBehaviourTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        // Mobs only move and think in chunks that are being used.
        game.run(level -> level.setChunkForced(0, 0, true));
        game.ticks(5);
    }

    @AfterEach
    void cleanUp() {
        game.cleanUp();
    }

    private Mob spawn(String id) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, SPOT, 0);
            assertNotNull(mob);
            mob.setNoAi(true);
            return mob;
        });
    }

    private static List<ItemEntity> items(ServerLevel level) {
        return level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(SPOT, 32, 32, 32));
    }

    private static void hit(LivingEntity victim, LivingEntity attacker, float amount) {
        victim.invulnerableTime = 0;
        victim.hurt(victim.level().damageSources().mobAttack(attacker), amount);
    }

    @Test
    void spawnsWithTheStatsFromTheFile() throws Exception {
        assertEquals(List.of(), game.load("""
                tank:
                  base: zombie
                  name: "&cTank"
                  health: 77
                  damage: 12
                  scale: 1.5
                  model: something
                  despawn: false
                  equipment: { hand: iron_axe }
                """).problems().stream().filter(p -> p.blocking()).toList());
        Mob mob = spawn("tank");
        game.ticks(3); // the game adds the weapon's damage on the mob's first tick
        game.run(level -> {
            assertEquals(77, mob.getMaxHealth());
            assertEquals(77, mob.getHealth());
            // The weapon comes on top, like for any mob: an iron axe adds 8.
            assertEquals(12, mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
            assertEquals(20, mob.getAttributeValue(Attributes.ATTACK_DAMAGE));
            assertEquals(1.5, mob.getAttributeValue(Attributes.SCALE));
            assertEquals("Tank", mob.getCustomName().getString());
            assertTrue(mob.getMainHandItem().is(Items.IRON_AXE));
            assertTrue(mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
            assertFalse(mob.isBaby());
            assertTrue(mob.isPersistenceRequired());
            assertEquals("something", mob.getData(ModAttachments.MODEL).model());
        });
    }

    @Test
    void remembersWhichMobItIsAfterSaving() throws Exception {
        game.load("tank:\n  base: zombie\n  model: something\n");
        Mob mob = spawn("tank");
        game.run(level -> {
            CompoundTag saved = new CompoundTag();
            assertTrue(mob.save(saved));
            mob.discard();
            Mob loaded = (Mob) EntityType.loadEntityRecursive(saved, level, entity -> entity);
            assertEquals("tank", Mobs.definitionOf(loaded).id());
            level.addFreshEntity(loaded);
            assertEquals("something", loaded.getData(ModAttachments.MODEL).model());
        });
    }

    @Test
    void attackSkillsHitTheVictimOnTopOfTheNormalDamage() throws Exception {
        game.load("""
                biter:
                  base: zombie
                  skills:
                    - when: attack
                      target: target
                      do:
                        - damage: 2
                        - effect: { id: slowness, seconds: 10, level: 3 }
                """);
        Mob mob = spawn("biter");
        Cow cow = game.call(level -> {
            Cow victim = EntityType.COW.create(level);
            victim.moveTo(SPOT);
            victim.setNoAi(true);
            level.addFreshEntity(victim);
            hit(victim, mob, 3);
            return victim;
        });
        game.ticks(3);
        game.run(level -> {
            // 10 health - 3 from the bite - 2 from the skill. The skill's own damage must not trigger it again.
            assertEquals(5, cow.getHealth());
            assertEquals(2, cow.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier());
            assertFalse(mob.hasEffect(MobEffects.MOVEMENT_SLOWDOWN));
        });
    }

    @Test
    void hurtSkillsRespectConditionsAndCooldown() throws Exception {
        game.load("""
                medic:
                  base: zombie
                  health: 20
                  armor: 0
                  skills:
                    - when: hurt
                      if: { health-below: 50% }
                      target: self
                      cooldown: 600
                      do:
                        - heal: 4
                """);
        Mob mob = spawn("medic");
        Mob enemy = spawn("zombie");
        game.run(level -> hit(mob, enemy, 5));
        game.ticks(3);
        assertEquals(15, mob.getHealth(), "above half health: nothing should happen");
        game.run(level -> hit(mob, enemy, 7));
        game.ticks(3);
        assertEquals(12, mob.getHealth(), "8 left, healed by 4");
        game.run(level -> hit(mob, enemy, 6));
        game.ticks(3);
        assertEquals(6, mob.getHealth(), "still on cooldown");
    }

    @Test
    void waitPausesTheSteps() throws Exception {
        game.load("""
                slow:
                  base: zombie
                  skills:
                    - when: spawn
                      target: self
                      do:
                        - effect: speed
                        - wait: 2
                        - effect: strength
                """);
        long[] spawnedAt = new long[1];
        Mob mob = game.call(level -> {
            spawnedAt[0] = level.getGameTime();
            return Mobs.spawnAny(level, "slow", SPOT, 0);
        });
        long deadline = System.currentTimeMillis() + 20_000;
        long[] strengthAt = new long[1];
        while (strengthAt[0] == 0 && System.currentTimeMillis() < deadline) {
            game.ticks(1);
            game.run(level -> {
                // It lasts 100 ticks, so what's left tells exactly when it began, however late we look.
                if (mob.hasEffect(MobEffects.DAMAGE_BOOST)) {
                    strengthAt[0] = level.getGameTime() - (100 - mob.getEffect(MobEffects.DAMAGE_BOOST).getDuration());
                }
                else if (level.getGameTime() > spawnedAt[0] + 2) assertTrue(mob.hasEffect(MobEffects.MOVEMENT_SPEED));
            });
        }
        long waited = strengthAt[0] - spawnedAt[0];
        assertTrue(waited >= 39 && waited <= 42, "waited " + waited + " ticks instead of 40");
    }

    @Test
    void dropsReplaceTheNormalOnes() throws Exception {
        game.load("""
                piggy:
                  base: cow
                  drops:
                    - { item: diamond, amount: 70 }
                    - { item: stick, chance: 0 }
                piggy_plus:
                  base: cow
                  keep-normal-drops: true
                  drops: [ emerald ]
                """);
        Mob mob = spawn("piggy");
        game.run(level -> {
            mob.kill();
            List<ItemEntity> items = items(level);
            assertTrue(items.stream().allMatch(item -> item.getItem().is(Items.DIAMOND)), items.toString());
            assertEquals(70, items.stream().mapToInt(item -> item.getItem().getCount()).sum());
            assertEquals(2, items.size(), "70 doesn't fit in one stack");
            items.forEach(ItemEntity::discard);
        });
        Mob plus = spawn("piggy_plus");
        game.run(level -> {
            plus.kill();
            List<ItemEntity> items = items(level);
            assertTrue(items.stream().anyMatch(item -> item.getItem().is(Items.EMERALD)));
            assertTrue(items.stream().anyMatch(item -> item.getItem().is(Items.BEEF)));
        });
    }

    @Test
    void deathSkillsStillRun() throws Exception {
        game.load("""
                egg:
                  base: cow
                  skills:
                    - when: hurt
                      do: [ summon: pig ]
                    - when: death
                      do: [ summon: { mob: chicken, amount: 3 } ]
                """);
        Mob mob = spawn("egg");
        game.run(level -> mob.hurt(level.damageSources().generic(), 1000));
        game.ticks(3);
        game.run(level -> {
            assertEquals(3, Mobs.countNearby(level, "chicken", SPOT, 10));
            assertEquals(0, Mobs.countNearby(level, "pig", SPOT, 10), "a deadly hit is a death, not a hurt");
        });
    }

    @Test
    void mobsThatSummonThemselvesStop() throws Exception {
        game.load("""
                rabbit:
                  base: zombie
                  skills:
                    - when: spawn
                      do:
                        - summon: { mob: rabbit, amount: 2, max-nearby: 200 }
                """);
        spawn("rabbit");
        game.ticks(30);
        int count = game.call(level -> Mobs.countNearby(level, "rabbit", SPOT, 60));
        assertEquals(127, count, "2 each, but only 6 generations deep: 1+2+4+8+16+32+64");
        game.ticks(10);
        assertEquals(count, (int) game.call(level -> Mobs.countNearby(level, "rabbit", SPOT, 60)));
    }

    @Test
    void timersRepeatAndSummonsAreCapped() throws Exception {
        game.load("""
                queen:
                  base: zombie
                  skills:
                    - when: timer
                      every: 0.5
                      do:
                        - summon: { mob: drone, amount: 2, max-nearby: 5 }
                drone:
                  base: zombie
                """);
        spawn("queen");
        game.ticks(100);
        assertEquals(5, (int) game.call(level -> Mobs.countNearby(level, "drone", SPOT, 10)));
    }

    @Test
    void fireProofMobsDontBurn() throws Exception {
        game.load("imp:\n  base: zombie\n  fire-proof: true\n");
        Mob mob = spawn("imp");
        game.run(level -> {
            mob.igniteForSeconds(10);
            assertFalse(mob.hurt(level.damageSources().onFire(), 5));
        });
        game.ticks(3);
        assertFalse(mob.isOnFire());
        assertEquals(20, mob.getHealth());
    }

    @Test
    void playersWithinFindsOnlyPlayersInRange() throws Exception {
        game.load("""
                witchy:
                  base: zombie
                  skills:
                    - when: timer
                      every: 0.1
                      if: { players-nearby: 5 }
                      target: { players-within: 5 }
                      do:
                        - effect: glowing
                        - message: "&ahello {player}, I am {mob}"
                """);
        Mob mob = spawn("witchy");
        FakePlayer player = game.addPlayer(SPOT.add(7, 0, 0));
        game.ticks(10);
        assertFalse(player.hasEffect(MobEffects.GLOWING), "too far away");
        game.run(level -> player.setPos(SPOT.add(3, 0, 0)));
        game.ticks(10);
        assertTrue(player.hasEffect(MobEffects.GLOWING));
        assertFalse(mob.hasEffect(MobEffects.GLOWING));
    }

    @Test
    void reloadChangesMobsThatAreAlreadyThere() throws Exception {
        game.load("changer:\n  base: zombie\n  model: one\n");
        Mob mob = spawn("changer");
        game.load("""
                changer:
                  base: zombie
                  model: two
                  skills:
                    - when: hurt
                      target: self
                      do: [ effect: speed ]
                """);
        game.run(level -> {
            assertEquals("two", mob.getData(ModAttachments.MODEL).model());
            mob.hurt(level.damageSources().generic(), 1);
        });
        game.ticks(3);
        assertTrue(mob.hasEffect(MobEffects.MOVEMENT_SPEED));

        // Removed from the files: it stays in the world as an ordinary zombie.
        game.load("other:\n  base: cow\n");
        game.ticks(3);
        assertTrue(mob.isAlive());
        assertEquals("", mob.getData(ModAttachments.MODEL).model());
        assertInstanceOf(Zombie.class, mob);
    }

    @Test
    void textsCanSayHowSomeoneIsDoing() throws Exception {
        game.load("""
                boss:
                  base: zombie
                  name: "The Boss"
                  health: 100
                  armor: 0
                  boss-bar: { title: "&c%caster:name% %caster:health:0%/%caster:max-health%" }
                """);
        Mob mob = spawn("boss");
        FakePlayer player = game.addPlayer(SPOT.add(4, 0, 0));
        game.ticks(3);
        ServerBossEvent bar = game.call(level -> BossBars.of(mob));
        assertEquals("The Boss 100/100", bar.getName().getString());
        game.run(level -> mob.hurt(level.damageSources().generic(), 25));
        game.ticks(3);
        assertEquals("The Boss 75/100", bar.getName().getString());
        game.run(level -> {
            player.setHealth(12.3f);
            assertEquals("12.3 12 20 boss: 75, level 1", Placeholders.fill("%player:health% %player:health:0% %player:max_health% boss: %caster:health%, level %caster:level%", player, mob, null));
            assertEquals("[] 0 overworld 0 0", Placeholders.fill("[%target:name%] %target:health% %player:world% %player:mana% %player:reputation%", player, mob, null));
            assertEquals("50% of 100%", Placeholders.fill("50% of 100%", player, mob, null));
            mob.setCustomName(net.minecraft.network.chat.Component.literal("Salt & Pepper &c"));
            assertEquals("Salt & Pepper &c", com.example.mobwright.config.TextColors.parse(Placeholders.fill("%caster:name%", player, mob, null)).getString());
            assertEquals("tell " + player.getScoreboardName() + " " + mob.getStringUUID(), Placeholders.fillCommand("tell %player:name% %caster:name%", player, mob));
        });
    }

    @Test
    void bossBarFollowsHealthAndShowsToPlayersNearby() throws Exception {
        game.load("""
                boss:
                  base: zombie
                  name: "&cThe Boss"
                  health: 100
                  armor: 0
                  boss-bar: { range: 10, color: purple }
                """);
        Mob mob = spawn("boss");
        FakePlayer near = game.addPlayer(SPOT.add(4, 0, 0));
        FakePlayer far = game.addPlayer(SPOT.add(-14, 0, 0));
        game.ticks(3);
        ServerBossEvent bar = game.call(level -> BossBars.of(mob));
        game.run(level -> {
            assertEquals("The Boss", bar.getName().getString());
            assertTrue(bar.getPlayers().contains(near));
            assertFalse(bar.getPlayers().contains(far));
            assertEquals(1, bar.getProgress());
            mob.hurt(level.damageSources().generic(), 25);
        });
        game.ticks(3);
        assertEquals(0.75f, bar.getProgress());

        game.run(level -> near.setPos(SPOT.add(0, 200, 0)));
        game.ticks(3);
        assertTrue(bar.getPlayers().isEmpty(), "the player left");

        game.run(level -> {
            near.setPos(SPOT.add(4, 0, 0));
            mob.kill();
        });
        game.ticks(3);
        assertEquals(0, bar.getProgress());
        assertTrue(bar.getPlayers().contains(near), "still falling over");
        game.ticks(30);
        assertTrue(bar.getPlayers().isEmpty(), "gone with the mob");
        assertNull(game.call(level -> BossBars.of(mob)));
    }
}
