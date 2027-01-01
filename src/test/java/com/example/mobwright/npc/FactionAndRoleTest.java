package com.example.mobwright.npc;

import com.example.mobwright.editor.Editing;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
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

import static org.junit.jupiter.api.Assertions.*;

/** Factions, reputation, and the jobs of NPCs. */
@ExtendWith(EphemeralTestServerProvider.class)
class FactionAndRoleTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(x, z, true);
        });
        Files.createDirectories(folder.resolve("factions"));
        Files.writeString(folder.resolve("factions/test.yml"), """
                town: { name: Town, enemies: bandits, hostile-below: -10, friendly-from: 20, on-hurt: -5, on-kill: -20, on-enemy-kill: 7 }
                bandits: { name: Bandits, start: -60 }
                """);
        assertEquals(List.of(), game.load("""
                bandit: { base: zombie, faction: bandits, health: 20 }
                militia: { base: zombie, faction: town, health: 100 }
                """).problems());
        assertEquals(List.of(), game.loadNpcs("""
                guard:
                  faction: town
                  role: { type: guard, damage: 8, range: 12 }
                  dialog: Hello
                calm_guard:
                  role: { type: guard, damage: 8, ignores: [zombie] }
                archer:
                  faction: town
                  equipment: { hand: bow }
                  role: guard
                shop:
                  faction: town
                  role:
                    type: trader
                    friend-discount: 50%
                    restock: 0.05
                    trades:
                      - { item: 3 bread, price: 4 emerald }
                      - { item: cake, price: [2 emerald, egg], stock: 2 }
                      - { item: diamond, price: emerald, reputation: 20 }
                talker:
                  faction: town
                  role: { type: trader, trades: [ { item: bread, price: emerald } ] }
                  dialog:
                    start:
                      text: Hi
                      answers: [ { text: All }, { text: Friends, min-reputation: 20 }, { text: Strangers, max-reputation: 19 } ]
                helper:
                  role: { type: follower, price: 3 emerald, time: 0.2, damage: 6 }
                """).problems());
        game.ticks(3);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private NpcEntity place(String id, Vec3 spot) {
        NpcEntity npc = game.call(level -> NpcEntity.place(level, Mobs.npcs().get(id), spot, 0));
        game.ticks(2);
        return npc;
    }

    private Mob spawn(String id, Vec3 spot, boolean thinks) {
        return game.call(level -> {
            Mob mob = Mobs.spawnAny(level, id, spot, 0);
            mob.setNoAi(!thinks);
            return mob;
        });
    }

    private void hit(LivingEntity victim, ServerPlayer player, float amount) {
        game.run(level -> {
            victim.invulnerableTime = 0;
            victim.hurt(level.damageSources().playerAttack(player), amount);
        });
    }

    private int reputation(ServerPlayer player, String faction) {
        return game.<Integer>call(level -> Factions.reputation(player, Mobs.factions().get(faction)));
    }

    private void waitUntil(String what, int ticks, BooleanSupplier done) {
        for (int i = 0; i < ticks; i += 2) {
            if (game.call(level -> done.getAsBoolean())) return;
            game.ticks(2);
        }
        fail("didn't happen in " + ticks + " ticks: " + what);
    }

    private List<String> click(ServerPlayer player, NpcEntity npc) {
        return game.call(level -> {
            npc.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            return Conversations.choices(player);
        });
    }

    private void choose(ServerPlayer player, int answer) {
        game.run(level -> Conversations.answer(player, Conversations.current(player).getKey(), answer));
    }

    // ------------------------------------------------------------------ factions

    @Test
    void ranksAreReadForMobsAndNpcs() throws Exception {
        assertEquals(1, Mobs.definitions().get("bandit").rank(), "without a rank: 1");
        assertEquals(1, game.load("""
                bandit: { base: zombie, faction: bandits, rank: 3 }
                king: { base: zombie, faction: bandits, rank: 9 }
                """).problems().size(), "rank 9 is too high");
        assertEquals(3, Mobs.definitions().get("bandit").rank());
        assertEquals(List.of(), game.load("bandit: { base: zombie, faction: bandits, rank: 3 }").problems());
        assertEquals(List.of(), game.loadNpcs("""
                captain: { faction: town, rank: 4, role: guard }
                """).problems());
        assertEquals(4, Mobs.npcs().get("captain").rank());
    }

    @Test
    void enemiesFightAndFriendsDont() {
        Mob bandit = spawn("bandit", SPOT, true);
        Mob militia = spawn("militia", SPOT.add(5, 0, 0), true);
        Mob other = spawn("militia", SPOT.add(5, 0, 2), true);
        waitUntil("they attack each other", 100, () -> bandit.getTarget() != null && militia.getTarget() == bandit);
        game.run(level -> {
            militia.setTarget(null);
            militia.setTarget(other);
            assertNull(militia.getTarget());
        });
    }

    @Test
    void membersLeavePlayersAloneUntilTheirReputationIsBad() {
        Mob militia = spawn("militia", SPOT, true);
        ServerPlayer player = game.addPlayer(SPOT.add(4, 0, 0));
        game.ticks(60);
        assertNull(militia.getTarget(), "a zombie of the town attacks someone who did nothing");
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), -11));
        waitUntil("now it attacks", 100, () -> militia.getTarget() == player);
    }

    @Test
    void reputationFollowsDeeds() {
        ServerPlayer player = game.addPlayer(SPOT.add(4, 0, 0));
        Mob militia = spawn("militia", SPOT, false);
        Mob friend = spawn("militia", SPOT.add(0, 0, 3), true);
        assertEquals(0, reputation(player, "town"));
        assertEquals(-60, reputation(player, "bandits"));
        hit(militia, player, 1);
        assertEquals(-5, reputation(player, "town"));
        waitUntil("a friend comes to help", 60, () -> friend.getTarget() == player);
        hit(militia, player, 1000);
        assertEquals(-30, reputation(player, "town"), "hurt again and killed");

        hit(spawn("bandit", SPOT, false), player, 1000);
        assertEquals(-23, reputation(player, "town"), "killed an enemy");
        assertEquals(-85, reputation(player, "bandits"));
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), 200));
        assertEquals(Faction.MAX, reputation(player, "town"));
    }

    @Test
    void npcsDontTalkToEnemiesAndShowOnlyFittingAnswers() {
        NpcEntity talker = place("talker", SPOT);
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        assertEquals(List.of("All", "Strangers", "What do you sell?"), click(player, talker));
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), 30));
        assertEquals(List.of("All", "Friends", "What do you sell?"), click(player, talker));
        choose(player, 0);
        assertEquals(List.of(), game.call(level -> Conversations.choices(player)));
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), -60));
        assertEquals(List.of(), click(player, talker));
    }

    // ------------------------------------------------------------------ guards

    @Test
    void guardsKillMonstersAndGoBack() {
        NpcEntity guard = place("guard", SPOT);
        Mob pig = spawn("minecraft:pig", SPOT.add(-2, 0, 0), false);
        Mob zombie = spawn("minecraft:zombie", SPOT.add(7, 0, 0), false);
        Mob creeper = spawn("minecraft:creeper", SPOT.add(0, 0, 4), false);
        waitUntil("the zombie dies", 400, () -> !zombie.isAlive());
        waitUntil("it walks home", 300, () -> guard.position().distanceTo(SPOT) < 1.2);
        assertTrue(creeper.isAlive() && creeper.getHealth() == creeper.getMaxHealth(), "creepers explode, so it stays away from them");
        assertEquals(pig.getMaxHealth(), pig.getHealth());
        assertTrue(guard.isAlive());
    }

    @Test
    void guardsCanIgnoreSomeMonsters() {
        NpcEntity guard = place("calm_guard", SPOT);
        Mob zombie = spawn("minecraft:zombie", SPOT.add(2, 0, 0), false);
        Mob skeleton = spawn("minecraft:skeleton", SPOT.add(6, 0, 0), false);
        waitUntil("the skeleton dies", 400, () -> !skeleton.isAlive());
        game.ticks(40);
        assertNull(guard.getTarget());
        assertEquals(zombie.getMaxHealth(), zombie.getHealth());
    }

    @Test
    void guardsAttackEnemyPlayersAndArchersShoot() {
        NpcEntity archer = place("archer", SPOT);
        Mob bandit = spawn("bandit", SPOT.add(9, 0, 0), false);
        waitUntil("an arrow hits", 300, () -> bandit.getHealth() < bandit.getMaxHealth());
        assertTrue(archer.position().distanceTo(SPOT) < 4, "archers keep their distance");
        game.run(level -> bandit.discard());
        ServerPlayer player = game.addPlayer(SPOT.add(5, 0, 0));
        game.ticks(40);
        assertNull(archer.getTarget());
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), -50));
        waitUntil("it attacks the player", 100, () -> archer.getTarget() == player);
    }

    // ------------------------------------------------------------------ traders

    private Shop.Menu open(ServerPlayer player, NpcEntity npc) {
        return game.call(level -> {
            // A pretend player can't open windows, so this does the same by hand.
            Shop.Menu menu = new Shop.Menu(7, player.getInventory(), new Shop(npc, (Role.Trader) npc.role(), player));
            player.containerMenu = menu;
            return menu;
        });
    }

    private void buy(ServerPlayer player, Shop.Menu menu, int trade, boolean shiftClick) {
        game.run(level -> {
            menu.setSelectionHint(trade);
            menu.tryMoveItems(trade);
            menu.clicked(2, 0, shiftClick ? ClickType.QUICK_MOVE : ClickType.PICKUP, player);
            if (!shiftClick) {
                player.getInventory().placeItemBackInInventory(menu.getCarried());
                menu.setCarried(ItemStack.EMPTY);
            }
        });
    }

    private int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        return game.<Integer>call(level -> player.getInventory().countItem(item));
    }

    @Test
    void tradingTakesThePriceAndRespectsTheStock() {
        NpcEntity shop = place("shop", SPOT);
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.run(level -> {
            player.getInventory().add(new ItemStack(Items.EMERALD, 64));
            player.getInventory().add(new ItemStack(Items.EGG, 16));
        });
        Shop.Menu menu = open(player, shop);
        assertEquals(2, menu.getOffers().size(), "diamonds are only for friends");
        assertTrue(game.<Boolean>call(level -> menu.stillValid(player)));
        buy(player, menu, 0, false);
        assertEquals(3, count(player, Items.BREAD));
        game.run(level -> menu.removed(player));
        assertEquals(60, count(player, Items.EMERALD));

        // Two players, and two cakes.
        ServerPlayer second = game.addPlayer(SPOT.add(-2, 0, 0));
        game.run(level -> {
            second.getInventory().add(new ItemStack(Items.EMERALD, 10));
            second.getInventory().add(new ItemStack(Items.EGG, 4));
        });
        Shop.Menu mine = open(player, shop);
        Shop.Menu theirs = open(second, shop);
        buy(player, mine, 1, true); // shift-click buys as many as it can
        assertEquals(2, count(player, Items.CAKE));
        buy(second, theirs, 1, false);
        assertEquals(0, count(second, Items.CAKE), "sold out for everyone");
        game.run(level -> {
            mine.removed(player);
            theirs.removed(second);
        });
        assertEquals(56, count(player, Items.EMERALD));
        assertEquals(14, count(player, Items.EGG));
        assertEquals(10, count(second, Items.EMERALD), "nothing was taken");

        game.ticks(65); // restock: 0.05 minutes is 60 ticks
        Shop.Menu later = open(second, shop);
        buy(second, later, 1, false);
        assertEquals(1, count(second, Items.CAKE));
        game.run(level -> second.setPos(SPOT.add(20, 0, 0)));
        assertFalse(game.<Boolean>call(level -> later.stillValid(second)));
    }

    @Test
    void friendsPayLessAndSeeMore() {
        NpcEntity shop = place("shop", SPOT);
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.run(level -> Factions.change(player, Mobs.factions().get("town"), 20));
        Shop.Menu menu = open(player, shop);
        assertEquals(3, menu.getOffers().size());
        assertEquals(2, menu.getOffers().getFirst().getCostA().getCount());
    }

    // ------------------------------------------------------------------ followers

    @Test
    void followersCostMoneyFollowFightAndGoHome() {
        NpcEntity helper = place("helper", SPOT);
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        assertEquals(List.of("Come with me (3 Emerald)", "Goodbye"), click(player, helper));
        choose(player, 0);
        assertFalse(helper.isHired(), "no money");
        game.run(level -> player.getInventory().add(new ItemStack(Items.EMERALD, 5)));
        click(player, helper);
        choose(player, 0);
        assertTrue(helper.isHired());
        assertEquals(2, count(player, Items.EMERALD));

        game.run(level -> player.setPos(SPOT.add(9, 0, 0)));
        waitUntil("it follows", 120, () -> helper.distanceTo(player) < 5);
        assertEquals(List.of("Wait here", "You can go home now", "Goodbye"), click(player, helper));
        choose(player, 2); // it wouldn't walk away in the middle of a talk

        // Its time is up after 240 ticks.
        waitUntil("it leaves", 300, () -> !helper.isHired());
        waitUntil("it's home", 300, () -> helper.position().distanceTo(SPOT) < 1.2);
    }

    @Test
    void followersHelpAndRememberTheirBoss() {
        NpcEntity helper = place("helper", SPOT);
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.run(level -> helper.hire(player, new Role.Follower(null, 0, true, 6, "", com.example.mobwright.config.Needs.NONE)));
        Mob pig = spawn("minecraft:pig", SPOT.add(4, 0, 0), false);
        game.run(level -> {
            player.tickCount = 200;
            player.setLastHurtMob(pig);
        });
        waitUntil("it helps", 200, () -> !pig.isAlive());

        NpcEntity loaded = game.call(level -> {
            CompoundTag tag = new CompoundTag();
            helper.setWaiting(true);
            assertTrue(helper.save(tag));
            helper.discard();
            NpcEntity copy = (NpcEntity) EntityType.create(tag, level).orElseThrow();
            level.addFreshEntity(copy);
            return copy;
        });
        assertTrue(loaded.isWaiting());
        assertSame(player, game.call(level -> loaded.boss()));
    }

    // ------------------------------------------------------------------ the editor's side

    @Test
    void draftChangesRolesAndTrades() {
        NpcDraft draft = new NpcDraft("a", """
                a:
                  name: A
                  role:
                    type: trader
                    trades:
                      - item: cake
                        price: 2 emerald
                        stock: 2
                  dialog:
                    start:
                      text: Hi
                      answers:
                        - text: Secret
                          min-reputation: 20
                """);
        NpcDraft.setPrice(draft.trades().getFirst(), 1, "egg");
        assertEquals("egg", NpcDraft.price(draft.trades().getFirst(), 1));
        draft.addTrade();
        assertEquals(2, draft.trades().size());
        String yaml = draft.yaml();
        assertTrue(yaml.contains("stock: 2") && yaml.contains("min-reputation: 20"), "keeps what it doesn't show: " + yaml);

        draft.setRole("guard");
        assertTrue(draft.yaml().contains("  role: guard\n"), draft.yaml());
        draft.setRole("trader");
        assertEquals(yaml, draft.yaml(), "trying another role doesn't lose anything");
        game.run(level -> {
            assertEquals(List.of(), Editing.write(EntryKind.NPC, "a", yaml, level.registryAccess()));
            assertTrue(Editing.write(EntryKind.NPC, "a", "a:\n  role: { type: trader, trades: [ { item: 99 cake, price: egg } ] }\n", level.registryAccess())
                    .toString().contains("between 1 and 1"));
            assertTrue(Editing.write(EntryKind.NPC, "a", "a:\n  role: gard\n", level.registryAccess()).toString().contains("Did you mean 'guard'?"));
        });
    }
}
