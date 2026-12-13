package com.example.mobwright.work;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import com.example.mobwright.npc.NpcDraft;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.npc.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Workers, the task board and buildings. The grass is at y -61. */
@ExtendWith(EphemeralTestServerProvider.class)
class WorkerTest {
    private static final BlockPos HOME = new BlockPos(8, -60, 8);
    private static final BlockPos CHEST = HOME.offset(-3, 0, 0);

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(x, z, true);
        });
        assertEquals(List.of(), game.load("{}").problems());
        assertEquals(List.of(), game.loadNpcs("""
                farmer: { role: { type: worker, jobs: [farmer], range: 10, speed: 10 } }
                lumberjack: { role: { type: worker, jobs: [lumberjack], range: 10, speed: 10 } }
                miner: { role: { type: worker, jobs: [ { miner: [coal_ore, "#iron_ores"] } ], range: 10, speed: 10 } }
                gatherer: { role: { type: worker, jobs: [ { gatherer: [stick, bread] } ], range: 10, speed: 10 } }
                hauler: { role: { type: worker, jobs: [ { hauler: Mine } ], range: 10, storage: Store, speed: 10 } }
                builder: { role: { type: worker, jobs: [builder], range: 10, speed: 20 } }
                dayworker: { role: { type: worker, jobs: [farmer], time: day, speed: 10 } }
                """).problems());
        game.ticks(3);
    }

    @AfterEach
    void cleanUp() {
        game.cleanUp();
        game.run(level -> {
            while (!TaskBoard.of(level).tasks().isEmpty()) TaskBoard.of(level).remove(TaskBoard.of(level).tasks().getFirst().number());
            for (BlockPos pos : BlockPos.betweenClosed(-8, -63, -8, 24, -45, 24)) {
                BlockState natural = pos.getY() == -61 ? Blocks.GRASS_BLOCK.defaultBlockState() : pos.getY() < -61 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState();
                if (level.getBlockState(pos) == natural) continue;
                if (level.getBlockEntity(pos) instanceof Container container) container.clearContent();
                level.setBlock(pos, natural, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        });
        game.cleanUp();
    }

    private NpcEntity place(String id) {
        return game.call(level -> NpcEntity.place(level, Mobs.npcs().get(id), Vec3.atBottomCenterOf(HOME), 0));
    }

    private void set(BlockPos pos, BlockState state) { game.run(level -> level.setBlockAndUpdate(pos, state)); }

    private void chest(BlockPos pos, String name, ItemStack... items) {
        game.run(level -> {
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(pos);
            if (!name.isEmpty()) chest.applyComponents(net.minecraft.core.component.DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal(name)).build(),
                    net.minecraft.core.component.DataComponentPatch.EMPTY);
            for (int i = 0; i < items.length; i++) chest.setItem(i, items[i]);
        });
    }

    private int in(BlockPos chest, net.minecraft.world.item.Item item) {
        return game.<Integer>call(level -> level.getBlockEntity(chest) instanceof Container container ? container.countItem(item) : 0);
    }

    private boolean is(BlockPos pos, Block block) { return game.<Boolean>call(level -> level.getBlockState(pos).is(block)); }

    private void waitUntil(String what, NpcEntity worker, int ticks, BooleanSupplier done) {
        for (int i = 0; i < ticks; i += 2) {
            if (done.getAsBoolean()) return;
            game.ticks(2);
        }
        fail("didn't happen in " + ticks + " ticks: " + what + ". It says: " + worker.worker().status() + " and is at " + worker.position()
                + " and has " + worker.worker().bags().getItems());
    }

    private void add(Task task) { game.run(level -> TaskBoard.of(level).add(task)); }

    private int tasks() { return game.<Integer>call(level -> TaskBoard.of(level).tasks().size()); }

    // ------------------------------------------------------------------ jobs

    @Test
    void farmersHarvestPlantAgainAndFillEmptyFields() {
        chest(CHEST, "", new ItemStack(Items.CARROT, 3));
        BlockPos field = HOME.offset(3, 0, 0);
        game.run(level -> {
            for (int z = 0; z < 3; z++) level.setBlockAndUpdate(field.offset(0, -1, z), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
            level.setBlockAndUpdate(field, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            level.setBlockAndUpdate(field.south(), ((CropBlock) Blocks.POTATOES).getStateForAge(3));
        });
        NpcEntity npc = place("farmer");
        waitUntil("the wheat is planted again", npc, 400, () -> game.<Boolean>call(level -> level.getBlockState(field).is(Blocks.WHEAT)
                && !((CropBlock) Blocks.WHEAT).isMaxAge(level.getBlockState(field))));
        waitUntil("the wheat is in the chest", npc, 400, () -> in(CHEST, Items.WHEAT) == 1);
        waitUntil("the empty field is used", npc, 400, () -> game.<Boolean>call(level -> level.getBlockState(field.south(2)).getBlock() instanceof CropBlock));
        assertTrue(is(field.south(), Blocks.POTATOES), "it pulled out something that wasn't ripe");
    }

    @Test
    void lumberjacksFellTreesButNotHouses() {
        chest(CHEST, "");
        BlockPos tree = HOME.offset(4, 0, 0);
        BlockPos house = HOME.offset(0, 0, 5);
        game.run(level -> {
            level.setBlockAndUpdate(tree.below(), Blocks.DIRT.defaultBlockState());
            for (int y = 0; y < 5; y++) level.setBlockAndUpdate(tree.above(y), Blocks.OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(tree.above(5), Blocks.OAK_LEAVES.defaultBlockState());
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(house.above(y), Blocks.SPRUCE_LOG.defaultBlockState());
            // Somebody put this hedge on their roof.
            level.setBlockAndUpdate(house.above(3), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        });
        NpcEntity npc = place("lumberjack");
        waitUntil("the tree is in the chest", npc, 600, () -> in(CHEST, Items.OAK_LOG) == 5);
        assertTrue(is(tree, Blocks.OAK_SAPLING));
        game.ticks(100);
        assertTrue(is(house, Blocks.SPRUCE_LOG), "it took a house apart");
    }

    @Test
    void minersTakeOnlyWhatTheyShouldAndCanReach() {
        chest(CHEST, "");
        BlockPos ore = HOME.offset(4, 0, 0);
        set(ore, Blocks.COAL_ORE.defaultBlockState());
        set(ore.east(), Blocks.DEEPSLATE_IRON_ORE.defaultBlockState());
        set(ore.south(), Blocks.GOLD_ORE.defaultBlockState());
        set(new BlockPos(6, -62, 10), Blocks.COAL_ORE.defaultBlockState()); // nobody can see it
        NpcEntity npc = place("miner");
        waitUntil("both are in the chest", npc, 600, () -> in(CHEST, Items.COAL) >= 1 && in(CHEST, Items.RAW_IRON) >= 1);
        game.ticks(60);
        assertTrue(is(ore.south(), Blocks.GOLD_ORE), "nobody asked for gold");
        assertTrue(is(new BlockPos(6, -62, 10), Blocks.COAL_ORE), "it can look through the ground");
    }

    @Test
    void gatherersPickUpWhatTheyShould() {
        chest(CHEST, "");
        game.run(level -> {
            for (ItemStack stack : List.of(new ItemStack(Items.STICK, 5), new ItemStack(Items.DIAMOND))) {
                ItemEntity item = new ItemEntity(level, 12.5, -60, 8.5, stack);
                item.setDeltaMovement(Vec3.ZERO);
                level.addFreshEntity(item);
            }
        });
        NpcEntity npc = place("gatherer");
        waitUntil("the sticks are in the chest", npc, 600, () -> in(CHEST, Items.STICK) == 5);
        assertEquals(0, in(CHEST, Items.DIAMOND));
    }

    @Test
    void haulersMoveThingsBetweenNamedChests() {
        BlockPos store = HOME.offset(4, 0, 0);
        BlockPos other = HOME.offset(0, 0, 4);
        chest(CHEST, "mine", new ItemStack(Items.RAW_IRON, 64), new ItemStack(Items.RAW_IRON, 20), new ItemStack(Items.COAL, 7));
        chest(store, "Store");
        chest(other, "", new ItemStack(Items.DIAMOND, 3));
        NpcEntity npc = place("hauler");
        waitUntil("everything is in the other chest", npc, 600, () -> in(store, Items.RAW_IRON) == 84 && in(store, Items.COAL) == 7);
        assertEquals(0, in(CHEST, Items.RAW_IRON));
        assertEquals(3, in(other, Items.DIAMOND));
    }

    @Test
    void theyRestWhenItIsntTheirTime() {
        BlockPos field = HOME.offset(2, 0, 0);
        game.run(level -> {
            level.setBlockAndUpdate(field.below(), Blocks.FARMLAND.defaultBlockState());
            level.setBlockAndUpdate(field, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        });
        NpcEntity npc = place("dayworker");
        game.ticks(120); // it's always night in these tests
        assertTrue(game.<Boolean>call(level -> ((CropBlock) Blocks.WHEAT).isMaxAge(level.getBlockState(field))));
        assertEquals("I work by day.", npc.worker().status());
    }

    @Test
    void theirBagsAreSavedAndNeverLost() {
        NpcEntity npc = place("miner"); // no chest
        set(HOME.offset(2, 0, 0), Blocks.COAL_ORE.defaultBlockState());
        waitUntil("it has coal", npc, 400, () -> game.<Integer>call(level -> npc.worker().bags().countItem(Items.COAL)) > 0);
        game.run(level -> {
            CompoundTag tag = new CompoundTag();
            npc.addAdditionalSaveData(tag);
            int coal = npc.worker().bags().countItem(Items.COAL);
            npc.worker().bags().clearContent();
            npc.readAdditionalSaveData(tag);
            assertEquals(coal, npc.worker().bags().countItem(Items.COAL));
            npc.discard();
            assertEquals(coal, level.getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(3)).stream().mapToInt(item -> item.getItem().getCount()).sum());
        });
    }

    // ------------------------------------------------------------------ tasks

    @Test
    void haulersBringThings() {
        BlockPos store = HOME.offset(4, 0, 0);
        BlockPos target = HOME.offset(0, 0, 5);
        chest(store, "Store", new ItemStack(Items.BREAD, 50));
        chest(target, "");
        NpcEntity npc = place("hauler");
        add(new Task.Bring(new ItemStack(Items.BREAD), 70, target));
        waitUntil("all the bread there is arrived", npc, 600, () -> in(target, Items.BREAD) == 50);
        waitUntil("it says what's missing", npc, 200, () -> npc.worker().status().equals("I need 20 more Bread."));
        game.run(level -> ((Container) level.getBlockEntity(store)).setItem(0, new ItemStack(Items.BREAD, 64)));
        waitUntil("the task is done", npc, 600, () -> tasks() == 0);
        assertEquals(70, in(target, Items.BREAD));
        assertEquals(44, in(store, Items.BREAD));
    }

    @Test
    void minersDigHolesAndComeOutAgain() {
        chest(CHEST, "");
        set(new BlockPos(12, -62, 8), Blocks.OBSIDIAN.defaultBlockState()); // too hard for iron
        NpcEntity npc = place("miner");
        BoundingBox box = new BoundingBox(11, -63, 7, 13, -61, 9);
        add(new Task.Dig(box));
        waitUntil("the hole is finished", npc, 2500, () -> tasks() == 0);
        waitUntil("the dirt is in the chest", npc, 1000, () -> in(CHEST, Items.DIRT) == 26);
        assertTrue(is(new BlockPos(12, -62, 8), Blocks.OBSIDIAN));
    }

    private void copyCottage() throws Exception {
        Files.createDirectories(folder.resolve("buildings"));
        try (InputStream in = Buildings.class.getResourceAsStream("/examples/buildings/cottage.nbt")) {
            Files.copy(in, folder.resolve("buildings/cottage.nbt"));
        }
    }

    /** Checks every block of the plan, turned the way the game itself would do it. */
    private void assertCottage(BlockPos center, Rotation rotation, boolean complete) {
        Buildings.Building plan = game.call(level -> Buildings.get("cottage"));
        BlockPos corner = center.offset(-3, 0, -3);
        game.run(level -> plan.blocks().forEach((at, state) -> {
            BlockPos pos = switch (rotation) {
                case NONE -> corner.offset(at);
                case CLOCKWISE_90 -> corner.offset(6 - at.getZ(), at.getY(), at.getX());
                default -> throw new IllegalArgumentException();
            };
            if (complete) assertEquals(state.rotate(rotation).toString(), level.getBlockState(pos).toString(), at.toShortString());
        }));
    }

    @Test
    void buildersBuildACottageFromWhatIsInTheChest() throws Exception {
        copyCottage();
        chest(CHEST.west(), "", new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.SPRUCE_PLANKS, 30), new ItemStack(Items.SPRUCE_LOG, 12),
                new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.SPRUCE_STAIRS, 42), new ItemStack(Items.SPRUCE_SLAB, 7), new ItemStack(Items.GLASS_PANE, 5),
                new ItemStack(Items.SPRUCE_DOOR), new ItemStack(Items.RED_BED), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.FURNACE), new ItemStack(Items.CHEST));
        BlockPos center = new BlockPos(12, -61, 12);
        // A hill, and something made by a player where the cottage has air.
        game.run(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(9, -60, 9, 11, -58, 15)) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(13, -60, 12), Blocks.GOLD_BLOCK.defaultBlockState());
        });
        NpcEntity npc = place("builder");
        add(new BuildTask("cottage", center, Rotation.CLOCKWISE_90, true));
        waitUntil("only the torches are missing", npc, 12000, () -> npc.worker().status().startsWith("I need 2 more Torch"));
        assertTrue(is(new BlockPos(13, -60, 12), Blocks.GOLD_BLOCK), "it broke something a player made");
        game.run(level -> {
            level.setBlockAndUpdate(new BlockPos(13, -60, 12), Blocks.AIR.defaultBlockState());
            ((Container) level.getBlockEntity(CHEST.west())).setItem(20, new ItemStack(Items.TORCH, 5));
        });
        waitUntil("the cottage is finished", npc, 2000, () -> tasks() == 0);
        assertCottage(center, Rotation.CLOCKWISE_90, true);
        waitUntil("the rest goes back", npc, 1000, () -> in(CHEST.west(), Items.TORCH) == 3);
        assertEquals(1, game.<Integer>call(level -> (int) BlockPos.betweenClosedStream(center.offset(-3, 1, -3), center.offset(3, 2, 3))
                .filter(pos -> level.getBlockState(pos).getBlock() instanceof DoorBlock && level.getBlockState(pos).getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER).count()));
    }

    @Test
    void buildersDontDigBeforeTheyHaveBlocks() throws Exception {
        copyCottage();
        NpcEntity npc = place("builder");
        add(new BuildTask("cottage", new BlockPos(12, -61, 12), Rotation.NONE, true));
        waitUntil("it says what it needs", npc, 400, () -> npc.worker().status().startsWith("I need 43 more Cobblestone"));
        game.run(level -> assertTrue(BlockPos.betweenClosedStream(9, -61, 9, 15, -61, 15).allMatch(pos -> level.getBlockState(pos).is(Blocks.GRASS_BLOCK))));
    }

    @Test
    void severalBuildersShareAFreeBuildingAndItSurvivesSaving() throws Exception {
        copyCottage();
        BlockPos center = new BlockPos(12, -61, 12);
        place("builder");
        place("builder");
        NpcEntity npc = place("builder");
        add(new BuildTask("cottage", center, Rotation.NONE, false));
        game.ticks(60);
        game.run(level -> {
            TaskBoard board = TaskBoard.of(level);
            Task task = board.tasks().getFirst();
            assertFalse(task.describe(level).contains(" 0%"), task.describe(level));
            Task again = TaskBoard.read(board.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).tasks().getFirst();
            assertEquals(task.describe(level), again.describe(level));
            assertEquals(task.number(), again.number());
            // Goes on from what was saved.
            board.remove(task.number());
            board.add(again);
        });
        waitUntil("the cottage is finished", npc, 6000, () -> tasks() == 0);
        assertCottage(center, Rotation.NONE, true);
    }

    @Test
    void savedBuildingsCanBeBuilt() {
        BlockPos hut = new BlockPos(2, -60, 2);
        set(hut, Blocks.BRICKS.defaultBlockState());
        chest(hut.east(), "", new ItemStack(Items.DIAMOND));
        set(hut.above(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.DOUBLE));
        int worked = game.<Integer>call(level -> {
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), "mobwright building save my_hut 2 -60 2 3 -59 2");
            return Buildings.names().size();
        });
        assertEquals(1, worked);
        NpcEntity npc = place("builder");
        game.run(level -> level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), "mobwright task build my_hut 0 false 13 -60 8"));
        waitUntil("it's finished", npc, 1000, () -> tasks() == 0 && is(new BlockPos(13, -60, 8), Blocks.CHEST));
        assertTrue(is(new BlockPos(12, -60, 8), Blocks.BRICKS));
        assertEquals(0, in(new BlockPos(13, -60, 8), Items.DIAMOND), "it copied a diamond");
        assertTrue(is(new BlockPos(12, -59, 8), Blocks.SMOOTH_STONE_SLAB));
    }

    // ------------------------------------------------------------------ files

    @Test
    void mistakesAreExplained() throws Exception {
        List<String> problems = game.loadNpcs("""
                a: { role: { type: worker, jobs: [framer] } }
                b: { role: { type: worker, jobs: [ { miner: [cole_ore, "#nothing"] } ] } }
                c: { role: { type: worker } }
                d: { role: { type: worker, jobs: [ { farmer: wheat } ], time: noon } }
                """).problems().stream().map(Object::toString).toList();
        String all = String.join("\n", problems);
        for (String part : List.of("no job called 'framer'", "farmer", "no block called 'cole_ore'", "no group of blocks called '#nothing'", "no jobs yet", "has no options", "day, night or always")) {
            assertTrue(all.contains(part), part + " is missing in\n" + all);
        }
    }

    @Test
    void theEditorKeepsJobOptions() {
        NpcDraft draft = new NpcDraft("x", """
                x:
                  role:
                    type: worker
                    jobs: [farmer, { miner: [coal_ore] }]
                """);
        assertTrue(draft.hasJob("farmer") && draft.hasJob("miner"));
        draft.setJob("hauler", true);
        draft.setJob("farmer", false);
        NpcDraft again = new NpcDraft("x", draft.yaml());
        assertTrue(again.hasJob("miner") && again.hasJob("hauler") && !again.hasJob("farmer"));
        assertTrue(draft.yaml().contains("coal_ore"), draft.yaml());
    }

    @Test
    void theExampleWorkersAreFine() throws Exception {
        copyCottage();
        try (InputStream in = Buildings.class.getResourceAsStream("/examples/npcs/workers.yml")) {
            assertEquals(List.of(), game.loadNpcs(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).problems());
        }
        assertEquals(Map.of("farmhand", 2, "forester", 2, "carpenter", 2), game.call(level -> {
            Map<String, Integer> jobs = new java.util.HashMap<>();
            Mobs.npcs().forEach((id, npc) -> jobs.put(id, ((Role.Worker) npc.role()).jobs().size()));
            return jobs;
        }));
    }

    /** Otherwise it stays away from the chest for a minute and says that things are missing. */
    @Test
    void whoCantFindAWayAppearsCloseEnough() {
        chest(CHEST, "");
        game.run(level -> {
            Work work = Work.at(CHEST, 1, false, () -> true, () -> {}, "");
            Vec3 middle = Vec3.atCenterOf(CHEST);
            for (int i = 0; i < 1000; i++) {
                Vec3 spot = WorkGoal.spotFor(level, work, net.minecraft.world.entity.EntityType.ZOMBIE.getDimensions());
                assertTrue(Math.hypot(spot.x - middle.x, spot.z - middle.z) <= work.reach(), spot + " is too far from " + middle);
            }
        });
    }
}
