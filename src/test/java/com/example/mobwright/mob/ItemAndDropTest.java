package com.example.mobwright.mob;

import com.example.mobwright.item.CustomItems;
import com.example.mobwright.item.ItemDefinition;
import com.example.mobwright.spawning.SpawnRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Custom items, shared drop tables, rewards per player and natural spawning. */
@ExtendWith(EphemeralTestServerProvider.class)
class ItemAndDropTest {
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

    private void write(String kind, String yaml) throws Exception {
        Files.createDirectories(folder.resolve(kind));
        Files.writeString(folder.resolve(kind + "/test.yml"), yaml);
    }

    private void load(String mobs) throws Exception { assertEquals(List.of(), game.load(mobs).problems()); }

    private void assertProblem(String kind, String yaml, String words) throws Exception {
        write(kind, yaml);
        String problems = game.load("").problems().toString();
        assertTrue(problems.contains(words), () -> "'" + words + "' isn't in: " + problems);
        Files.delete(folder.resolve(kind + "/test.yml"));
    }

    private static ItemStack item(String id) { return Mobs.items().get(id).stack().copy(); }

    private Mob spawn(String id, Vec3 spot) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, spot, 0);
            assertNotNull(mob, id);
            mob.setNoAi(true);
            return mob;
        });
    }

    private void hit(LivingEntity victim, ServerPlayer attacker, float amount) {
        game.run(level -> {
            victim.invulnerableTime = 0;
            victim.hurt(level.damageSources().playerAttack(attacker), amount);
        });
    }

    private void use(ServerPlayer player) { game.run(level -> CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND)); }

    private List<ItemStack> drops() {
        return game.call(level -> level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(SPOT, 20, 20, 20)).stream().map(ItemEntity::getItem).toList());
    }

    // ------------------------------------------------------------------ items

    @Test
    void itemsGetWhatTheFileSays() throws Exception {
        write("items", """
                big_sword:
                  item: iron_sword
                  name: "&cBig Sword"
                  lore: [ one, "&btwo" ]
                  stats: { damage: 12, attack-speed: 1, health: 10, speed: 50% }
                  enchantments: { sharpness: 7 }
                  durability: 99
                  rarity: rare
                cap:
                  item: leather_helmet
                  color: "#ff0000"
                  stats: { armor: 5 }
                """);
        load("""
                knight:
                  base: zombie
                  equipment: { hand: big_sword, head: cap }
                """);
        Mob knight = spawn("knight", SPOT);
        game.ticks(3);
        game.run(level -> {
            ItemStack sword = knight.getMainHandItem();
            assertEquals("Big Sword", sword.getHoverName().getString());
            assertEquals(99, sword.getMaxDamage());
            assertEquals(2, sword.get(DataComponents.LORE).lines().size());
            assertEquals(7, sword.getEnchantmentLevel(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS)));
            // 3 of the zombie, and 11 on top, because the 12 on the item counts the 1 of a bare hand.
            assertEquals(14, knight.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.01);
            assertEquals(30, knight.getMaxHealth(), 0.01);
            assertEquals(0.23 * 1.5, knight.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.01);
            assertEquals(2 + 5, knight.getAttributeValue(Attributes.ARMOR), 0.01, "instead of the 1 of a leather cap");
        });
    }

    @Test
    void playersCanUseItemsWithSkills() throws Exception {
        write("items", """
                wand:
                  item: stick
                  skills:
                    - when: use
                      cooldown: 30
                      do:
                        - damage: 4
                          target: { looking-at: 10 }
                        - take: wand
                    - when: attack
                      target: target
                      do: [ effect: poison ]
                """);
        load("dummy:\n  base: cow\n  health: 100\n");
        Mob cow = spawn("dummy", SPOT.add(0, 0, 4));
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
            player.setItemInHand(InteractionHand.MAIN_HAND, item("wand").copyWithCount(5));
        });
        use(player);
        game.ticks(2);
        assertEquals(96, game.<Float>call(level -> cow.getHealth()), 0.01);
        assertEquals(4, game.<Integer>call(level -> player.getMainHandItem().getCount()));
        assertFalse(game.<Boolean>call(level -> cow.hasEffect(MobEffects.POISON)), "damage from a skill isn't a hit");

        use(player);
        game.ticks(2);
        assertEquals(96, game.<Float>call(level -> cow.getHealth()), 0.01, "it has to cool down");

        hit(cow, player, 1);
        game.ticks(2);
        assertTrue(game.<Boolean>call(level -> cow.hasEffect(MobEffects.POISON)));
    }

    @Test
    void wornItemsOnlyWorkInTheirSlot() throws Exception {
        write("items", """
                boots:
                  item: iron_boots
                  skills:
                    - when: timer
                      every: 0.1
                      target: self
                      do: [ effect: glowing ]
                """);
        load("a:\n  base: zombie\n  equipment: { hand: boots }\nb:\n  base: zombie\n  equipment: { feet: boots }\n");
        Mob holding = spawn("a", SPOT);
        Mob wearing = spawn("b", SPOT.add(3, 0, 0));
        game.ticks(6);
        assertFalse(game.<Boolean>call(level -> holding.hasEffect(MobEffects.GLOWING)));
        assertTrue(game.<Boolean>call(level -> wearing.hasEffect(MobEffects.GLOWING)));
    }

    @Test
    void summonedMobsHelpThePlayer() throws Exception {
        write("items", """
                horn:
                  item: stick
                  skills:
                    - when: use
                      do: [ summon: zombie ]
                """);
        load("dummy:\n  base: cow\n  health: 100\n");
        Mob cow = spawn("dummy", SPOT.add(5, 0, 0));
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> player.setItemInHand(InteractionHand.MAIN_HAND, item("horn")));
        game.run(level -> player.setLastHurtMob(cow)); // what a real punch does
        use(player);
        game.ticks(3);
        game.run(level -> {
            List<Mob> minions = Minions.of(player);
            assertEquals(1, minions.size());
            assertEquals(cow, minions.getFirst().getTarget());
        });
    }

    @Test
    void itemsChangeWithTheFile() throws Exception {
        write("items", "blade:\n  item: iron_sword\n  name: Old\n  stats: { damage: 5 }\n");
        load("");
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            ItemStack blade = item("blade");
            blade.setDamageValue(50);
            blade.set(DataComponents.CUSTOM_NAME, Component.literal("Bob's"));
            blade.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOOTING), 2);
            player.getInventory().setItem(3, blade);
        });
        write("items", "blade:\n  item: diamond_sword\n  name: New\n  stats: { damage: 9 }\n");
        load("");
        for (int i = 0; i < 40 && game.<Boolean>call(level -> player.getInventory().getItem(3).is(Items.IRON_SWORD)); i++) {
            game.run(level -> { // pretend players don't tick by themselves
                player.tickCount++;
                EventHooks.fireEntityTickPost(player);
            });
        }
        game.run(level -> {
            ItemStack blade = player.getInventory().getItem(3);
            assertTrue(blade.is(Items.DIAMOND_SWORD));
            assertEquals("New", blade.get(DataComponents.ITEM_NAME).getString());
            assertEquals("Bob's", blade.getHoverName().getString());
            assertEquals(50, blade.getDamageValue());
            assertEquals(2, blade.getEnchantmentLevel(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOOTING)));
            assertTrue(CustomItems.like(item("blade")).test(blade));
            assertFalse(CustomItems.like(new ItemStack(Items.DIAMOND_SWORD)).test(blade), "nobody loses it as a normal sword");
        });
    }

    @Test
    void explainsMistakesInItems() throws Exception {
        assertProblem("items", "a:\n  item: iron_swort\n", "Did you mean 'iron_sword'");
        assertProblem("items", "a:\n  item: stick\n  enchantments: { sharpnes: 1 }\n", "Did you mean 'sharpness'");
        assertProblem("items", "a:\n  item: stick\n  stats: { damge: 1 }\n", "Did you mean 'damage'");
        assertProblem("items", "a:\n  item: stick\n  skills: [ { when: death, do: [ heal: 1 ] } ]\n", "use, consume");
        assertProblem("items", "a:\n  item: stick\n  skills: [ { when: use, once: true, do: [ heal: 1 ] } ]\n", "only works for mobs");
        assertProblem("items", "a:\n  item: stick\n  skills: [ { when: consume, do: [ heal: 1 ] } ]\n", "can't eat");
        assertProblem("items", "bread:\n  item: stick\n", "already a normal item");
        assertProblem("mobs2", "", "[]");
        // Items can name each other, whatever the order.
        write("items", "a:\n  item: stick\n  skills: [ { when: use, target: self, do: [ give: b ] } ]\nb:\n  item: stick\n  skills: [ { when: use, target: self, do: [ give: a ] } ]\n");
        load("");
        ItemDefinition b = Mobs.items().get("b");
        assertEquals("b", b.id());
    }

    // ------------------------------------------------------------------ drops

    @Test
    void mobsShareDropTables() throws Exception {
        write("drops", """
                loot:
                  - { item: stick, amount: 2 }
                  - { table: pile, amount: 3 }
                  - { item: diamond, if: { on-fire: true } }
                  - { table: loot }
                pile:
                  pick: 1
                  drops:
                    - { item: apple, weight: 1000 }
                    - { nothing: true, weight: 0.001 }
                """);
        load("a:\n  base: cow\n  drops: [ { table: loot } ]\n");
        Mob mob = spawn("a", SPOT);
        game.run(level -> mob.kill());
        List<ItemStack> items = drops();
        // The table contains itself, so it stops after a while.
        int sticks = items.stream().filter(item -> item.is(Items.STICK)).mapToInt(ItemStack::getCount).sum();
        assertTrue(sticks >= 2 && sticks <= 20, "sticks: " + sticks);
        assertEquals(sticks / 2 * 3, items.stream().filter(item -> item.is(Items.APPLE)).mapToInt(ItemStack::getCount).sum(), 3);
        assertTrue(items.stream().noneMatch(item -> item.is(Items.DIAMOND)), "it wasn't on fire");
    }

    @Test
    void everyPlayerWhoHelpedGetsDrops() throws Exception {
        load("""
                boss:
                  base: cow
                  health: 100
                  drops: [ diamond ]
                  drops-for: each-player
                  min-damage-share: 20%
                """);
        Mob boss = spawn("boss", SPOT);
        ServerPlayer strong = game.addPlayer(SPOT.add(3, 0, 0));
        ServerPlayer helper = game.addPlayer(SPOT.add(-3, 0, 0));
        ServerPlayer lazy = game.addPlayer(SPOT.add(0, 0, 3));
        hit(boss, lazy, 1);
        hit(boss, helper, 30);
        hit(boss, strong, 1000);
        game.run(level -> {
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(SPOT, 20, 20, 20));
            assertEquals(2, items.size(), items.toString());
            assertEquals(java.util.Set.of(strong.getUUID(), helper.getUUID()), java.util.Set.copyOf(items.stream().map(ItemEntity::getTarget).toList()));
        });
    }

    @Test
    void explainsMistakesInDrops() throws Exception {
        assertProblem("drops", "a:\n  - { table: b }\n", "no drop table called 'b'");
        assertProblem("drops", "a:\n  - { item: stick, weight: 3 }\n", "together with 'pick'");
        assertProblem("drops", "a:\n  - { amount: 3 }\n", "either 'item' or 'table'");
    }

    // ------------------------------------------------------------------ natural spawning

    @Test
    void normalMobsAreReplaced() throws Exception {
        write("natural-spawns", "r:\n  mob: big_cow\n  replaces: pig\n");
        load("big_cow:\n  base: cow\n");
        game.run(level -> {
            Mob natural = EntityType.PIG.create(level);
            natural.moveTo(SPOT);
            EventHooks.finalizeMobSpawn(natural, level, level.getCurrentDifficultyAt(BlockPos.containing(SPOT)), MobSpawnType.NATURAL, null);
            level.addFreshEntity(natural);
            EntityType.PIG.spawn(level, BlockPos.containing(SPOT.add(3, 0, 0)), MobSpawnType.SPAWN_EGG);
        });
        game.ticks(3);
        assertEquals(1, game.<Integer>call(level -> Mobs.countNearby(level, "big_cow", SPOT, 10)));
        assertEquals(1, game.<Integer>call(level -> Mobs.countNearby(level, "pig", SPOT, 10)), "the one from an egg stays");
    }

    @Test
    void rulesSayWhyTheyDoNotWork() throws Exception {
        write("natural-spawns", """
                day: { mob: cow, time: day }
                high: { mob: cow, min-height: 100 }
                nether: { mob: cow, worlds: the_nether }
                jungle: { mob: cow, biomes: "#is_jungle" }
                dark: { mob: zombie }
                far: { mob: cow, distance-from-spawn: 100000 }
                deep: { mob: cow, where: underground }
                fine: { mob: cow, time: night, worlds: overworld, not-biomes: jungle, max-height: 0, where: surface }
                """);
        load("");
        game.run(level -> {
            BlockPos pos = BlockPos.containing(SPOT);
            assertEquals("only by day", Mobs.spawnRules().get("day").whyNot(level, pos, "cow"));
            assertEquals("too low", Mobs.spawnRules().get("high").whyNot(level, pos, "cow"));
            assertEquals("wrong world", Mobs.spawnRules().get("nether").whyNot(level, pos, "cow"));
            assertTrue(Mobs.spawnRules().get("jungle").whyNot(level, pos, "cow").startsWith("wrong biome"));
            assertTrue(Mobs.spawnRules().get("far").whyNot(level, pos, "cow").startsWith("too close"));
            assertEquals("only underground", Mobs.spawnRules().get("deep").whyNot(level, pos, "cow"));
            assertNull(Mobs.spawnRules().get("dark").whyNot(level, pos, "zombie"), "it's night");
            assertNull(Mobs.spawnRules().get("fine").whyNot(level, pos, "cow"));
        });
        assertProblem("natural-spawns", "a: { mob: cow, biomes: plain }\n", "Did you mean 'plains'");
        assertProblem("natural-spawns", "a: { mob: cow, biomes: \"#is_forrest\" }\n", "Did you mean '#is_forest'");
        assertProblem("natural-spawns", "a: { mob: cow, replaces: pig, group: 3 }\n", "does nothing together");
        assertProblem("natural-spawns", "a: { mob: cow, worlds: nether }\n", "no world called 'nether'");
    }
}
