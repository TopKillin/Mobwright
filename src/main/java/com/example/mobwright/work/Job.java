package com.example.mobwright.work;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.item.CustomItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/** Something a worker does by itself, again and again. A worker can have several. */
public sealed interface Job {
    List<String> TYPES = List.of("farmer", "lumberjack", "miner", "gatherer", "hauler", "builder");
    int UP_AND_DOWN = 12;

    /** The next bit of work, or null if there's none. */
    @Nullable
    Work find(Worker worker);

    /** How many of these it keeps in its bags instead of bringing them to the chest. */
    default int keeps(ItemStack stack) { return 0; }

    /** The closest block like this around the worker's home. */
    @Nullable
    private static BlockPos closest(Worker worker, Predicate<BlockPos> wanted) {
        ServerLevel level = worker.level();
        return BlockPos.findClosestMatch(worker.npc.blockPosition(), worker.range(), Math.min(worker.range(), UP_AND_DOWN),
                pos -> worker.isInRange(pos) && level.isLoaded(pos) && wanted.test(pos) && worker.isFree(pos)).map(BlockPos::immutable).orElse(null);
    }

    // ------------------------------------------------------------------ farmer

    /** Harvests what's ripe, plants it again, and fills empty fields. */
    record Farmer() implements Job {
        private static final int SEEDS = 16;

        @Nullable
        private static BlockState plantOf(ItemStack stack) {
            if (!(stack.getItem() instanceof BlockItem item) || CustomItems.isCustom(stack)) return null;
            return item.getBlock() instanceof CropBlock || item.getBlock() instanceof StemBlock ? item.getBlock().defaultBlockState() : null;
        }

        private static boolean isSeed(ItemStack stack) { return plantOf(stack) != null; }

        @Override
        public int keeps(ItemStack stack) { return isSeed(stack) ? SEEDS : 0; }

        private static boolean isRipe(ServerLevel level, BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop) return crop.isMaxAge(state);
            if (state.is(Blocks.NETHER_WART)) return state.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
            if (state.is(Blocks.SWEET_BERRY_BUSH)) return state.getValue(SweetBerryBushBlock.AGE) == SweetBerryBushBlock.MAX_AGE;
            // The lowest one stays and grows again.
            if (state.is(Blocks.SUGAR_CANE)) return level.getBlockState(pos.below()).is(Blocks.SUGAR_CANE) && !level.getBlockState(pos.below(2)).is(Blocks.SUGAR_CANE);
            if (!state.is(Blocks.PUMPKIN) && !state.is(Blocks.MELON)) return false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockState stem = level.getBlockState(pos.relative(side));
                if (stem.getBlock() instanceof AttachedStemBlock && stem.getValue(AttachedStemBlock.FACING) == side.getOpposite()) return true;
            }
            return false;
        }

        private static void harvest(Worker worker, BlockPos pos) {
            ServerLevel level = worker.level();
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.SWEET_BERRY_BUSH)) {
                worker.collect(Block.getDrops(state, level, pos, null), pos);
                level.setBlock(pos, state.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_CLIENTS);
                return;
            }
            boolean again = state.getBlock() instanceof CropBlock || state.is(Blocks.NETHER_WART);
            ItemStack seed = again ? state.getBlock().getCloneItemStack(level, pos, state) : ItemStack.EMPTY;
            if (!worker.breakBlock(pos) || !again || worker.count(stack -> stack.is(seed.getItem())) == 0) return;
            worker.use(stack -> stack.is(seed.getItem()), 1);
            level.setBlockAndUpdate(pos, state.getBlock().defaultBlockState());
        }

        @Override
        @Nullable
        public Work find(Worker worker) {
            ServerLevel level = worker.level();
            BlockPos ripe = closest(worker, pos -> isRipe(level, pos));
            if (ripe != null) return Work.at(ripe, 10, true, () -> isRipe(level, ripe), () -> harvest(worker, ripe), "I'm bringing in the harvest.");

            Predicate<BlockPos> empty = pos -> level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).is(Blocks.FARMLAND);
            BlockPos field = closest(worker, empty);
            if (field == null) return null;
            if (worker.count(Farmer::isSeed) == 0) return worker.fetch(Farmer::isSeed, SEEDS, null, "I'm getting seeds.");
            return Work.at(field, 8, false, () -> empty.test(field) && worker.count(Farmer::isSeed) > 0, () -> plant(worker, field), "I'm planting.");
        }

        private static void plant(Worker worker, BlockPos field) {
            ServerLevel level = worker.level();
            ItemStack seed = worker.bags().getItems().stream().filter(Farmer::isSeed).findFirst().orElseThrow();
            BlockState plant = plantOf(seed);
            if (!plant.canSurvive(level, field)) {
                worker.avoid(field);
                return;
            }
            worker.use(stack -> stack == seed, 1);
            level.setBlockAndUpdate(field, plant);
            level.playSound(null, field, plant.getSoundType(level, field, worker.npc).getPlaceSound(), worker.npc.getSoundSource(), 0.6f, 1);
        }
    }

    // ------------------------------------------------------------------ lumberjack

    /** Fells whole trees and plants new ones. Leaves log houses alone: they have no leaves that grew by themselves. */
    record Lumberjack() implements Job {
        private static final int BIGGEST = 200;

        private static boolean isFoot(ServerLevel level, BlockPos pos) {
            return level.getBlockState(pos).is(BlockTags.LOGS) && level.getBlockState(pos.below()).is(BlockTags.DIRT);
        }

        /** All logs of the tree that stands here. Empty if this isn't a tree. */
        private static Set<BlockPos> tree(ServerLevel level, BlockPos foot) {
            Set<BlockPos> logs = new LinkedHashSet<>(Set.of(foot));
            Deque<BlockPos> open = new ArrayDeque<>(logs);
            boolean leaves = false;
            while (!open.isEmpty()) {
                BlockPos log = open.poll();
                for (BlockPos near : BlockPos.betweenClosed(log.offset(-1, 0, -1), log.offset(1, 1, 1))) {
                    BlockState state = level.getBlockState(near);
                    if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) leaves = true;
                    if (!state.is(BlockTags.LOGS) || !logs.add(near.immutable())) continue;
                    if (logs.size() > BIGGEST) return Set.of();
                    open.add(near.immutable());
                }
            }
            return leaves ? logs : Set.of();
        }

        private static boolean isTree(Worker worker, BlockPos foot) {
            if (!tree(worker.level(), foot).isEmpty()) return true;
            worker.avoid(foot); // looking at a whole log house again and again would be slow
            return false;
        }

        /** "oak_log" grows from "oak_sapling". Null if it's from a tree we don't know. */
        @Nullable
        private static Block saplingOf(BlockState log) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
            String wood = id.getPath().replaceFirst("^stripped_", "").replaceFirst("_(log|wood)$", "");
            return BuiltInRegistries.BLOCK.getOptional(id.withPath(wood.equals("mangrove") ? "mangrove_propagule" : wood + "_sapling")).orElse(null);
        }

        @Override
        @Nullable
        public Work find(Worker worker) {
            ServerLevel level = worker.level();
            BlockPos foot = closest(worker, pos -> isFoot(level, pos) && worker.isFree(pos) && isTree(worker, pos));
            if (foot == null) return null;
            int ticks = Math.clamp(tree(level, foot).size() * 10L, 20, 300);
            return Work.at(foot, ticks, true, () -> isFoot(level, foot), () -> fell(worker, foot), "I'm cutting down a tree.");
        }

        private static void fell(Worker worker, BlockPos foot) {
            ServerLevel level = worker.level();
            Block sapling = saplingOf(level.getBlockState(foot));
            List<BlockPos> feet = new ArrayList<>();
            for (BlockPos log : tree(level, foot)) {
                if (worker.breakBlock(log) && log.getY() == foot.getY()) feet.add(log);
            }
            if (sapling == null) return;
            // Wide trees stood on four blocks, and need four saplings.
            for (BlockPos pos : feet) {
                if (sapling.defaultBlockState().canSurvive(level, pos)) level.setBlockAndUpdate(pos, sapling.defaultBlockState());
            }
        }
    }

    // ------------------------------------------------------------------ miner

    /** Breaks these blocks wherever they can be seen. Behind one is often the next. Also digs for tasks. */
    record Miner(Predicate<BlockState> blocks) implements Job {
        /** False if lava would come out. */
        static boolean isSafe(ServerLevel level, BlockPos pos) {
            for (Direction side : Direction.values()) if (level.getFluidState(pos.relative(side)).is(FluidTags.LAVA)) return false;
            return true;
        }

        private static boolean isVisible(ServerLevel level, BlockPos pos) {
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (level.getBlockState(next).getCollisionShape(level, next).isEmpty()) return true;
            }
            return false;
        }

        private boolean isWanted(Worker worker, BlockPos pos) {
            BlockState state = worker.level().getBlockState(pos);
            return blocks.test(state) && worker.canBreak(pos, state) && isVisible(worker.level(), pos) && isSafe(worker.level(), pos);
        }

        @Override
        @Nullable
        public Work find(Worker worker) {
            BlockPos pos = closest(worker, each -> isWanted(worker, each));
            if (pos == null) return null;
            BlockState state = worker.level().getBlockState(pos);
            return Work.at(pos, worker.ticksToBreak(pos, state), true, () -> isWanted(worker, pos), () -> worker.breakBlock(pos),
                    "I'm mining " + state.getBlock().getName().getString().toLowerCase(Locale.ROOT) + ".");
        }
    }

    // ------------------------------------------------------------------ gatherer

    /** Picks up things from the ground. */
    record Gatherer(Predicate<ItemStack> items) implements Job {
        private boolean isWanted(Worker worker, ItemEntity item) {
            return item.isAlive() && !item.hasPickUpDelay() && item.getTarget() == null && items.test(item.getItem())
                    && worker.isFree(item.blockPosition()) && worker.bags().canAddItem(item.getItem());
        }

        @Override
        @Nullable
        public Work find(Worker worker) {
            ItemEntity item = worker.level().getEntitiesOfClass(ItemEntity.class, new AABB(worker.home()).inflate(worker.range()), each -> isWanted(worker, each))
                    .stream().min(Comparator.comparingDouble(worker.npc::distanceToSqr)).orElse(null);
            if (item == null) return null;
            BlockPos spot = item.blockPosition();
            return new Work(spot, 1.8, 3, 4, false, () -> item.isAlive() && item.blockPosition().equals(spot), () -> {
                worker.npc.take(item, item.getItem().getCount());
                ItemStack rest = worker.bags().addItem(item.getItem());
                if (rest.isEmpty()) item.discard();
                else item.setItem(rest);
            }, "I'm picking things up.", false);
        }
    }

    // ------------------------------------------------------------------ hauler

    /** Empties the chests with this name into the worker's own storage. Also brings things for tasks. */
    record Hauler(String from) implements Job {
        private static final int STACKS = 9;

        @Override
        @Nullable
        public Work find(Worker worker) {
            if (from.isEmpty()) return null;
            List<Storage.Chest> storage = worker.storage();
            Predicate<ItemStack> fits = stack -> storage.stream().anyMatch(chest -> chest.hasRoomFor(stack));
            for (Storage.Chest chest : Storage.around(worker.level(), worker.home(), worker.range())) {
                if (chest.name().equalsIgnoreCase(from) && worker.isFree(chest.pos()) && chest.has(fits)) {
                    return worker.visit(chest, () -> empty(worker, chest, fits), "I'm emptying the chest \"" + from + "\".");
                }
            }
            return null;
        }

        private static void empty(Worker worker, Storage.Chest chest, Predicate<ItemStack> fits) {
            for (int stacks = 0; stacks < STACKS; stacks++) {
                ItemStack taken = chest.take(stack -> fits.test(stack) && worker.bags().canAddItem(stack), 64);
                if (taken.isEmpty()) return;
                ItemStack rest = worker.bags().addItem(taken);
                if (!rest.isEmpty()) worker.collect(List.of(chest.put(rest)), worker.npc.blockPosition());
            }
        }
    }

    // ------------------------------------------------------------------ builder

    /** Only works on tasks. */
    record Builder() implements Job {
        @Override
        @Nullable
        public Work find(Worker worker) { return null; }
    }

    // ------------------------------------------------------------------ reading

    /** Reads the {@code jobs} of a worker: names like {@code farmer}, or with an option like {@code miner: [coal_ore]}. */
    static List<Job> parseAll(ConfigNode options, GameLookup lookup) {
        List<Job> jobs = new ArrayList<>();
        for (ConfigNode node : options.items("jobs")) {
            if (node.isMap()) {
                for (String name : node.keys()) add(jobs, parse(name, node, node.get(name), lookup));
                continue;
            }
            String text = node.asText();
            if (text == null) continue;
            // The editor writes them with commas in between.
            for (String name : text.split(" *, *")) add(jobs, parse(name, null, node, lookup));
        }
        if (!options.has("jobs")) options.warn("this worker has no jobs yet. Add something like 'jobs: [farmer]'");
        return List.copyOf(jobs);
    }

    private static void add(List<Job> jobs, @Nullable Job job) { if (job != null) jobs.add(job); }

    /**
     * @param options null if it's only a name. Otherwise it holds what belongs to the job, under its name
     * @param place   where to note a problem
     */
    @Nullable
    private static Job parse(String name, @Nullable ConfigNode options, ConfigNode place, GameLookup lookup) {
        if (options != null && List.of("farmer", "lumberjack", "builder").contains(name)) {
            place.error("'" + name + "' has no options. Just write '- " + name + "'");
            return null;
        }
        return switch (name) {
            case "farmer" -> new Farmer();
            case "lumberjack" -> new Lumberjack();
            case "builder" -> new Builder();
            case "miner" -> new Miner(options == null ? state -> state.is(Tags.Blocks.ORES) : lookup.blocks(options, name));
            case "gatherer" -> {
                if (options == null) yield new Gatherer(stack -> true);
                List<Predicate<ItemStack>> wanted = new ArrayList<>();
                for (ConfigNode item : options.items(name)) {
                    ItemStack stack = lookup.item(item);
                    if (stack != null) wanted.add(CustomItems.like(stack));
                }
                yield new Gatherer(stack -> wanted.stream().anyMatch(each -> each.test(stack)));
            }
            case "hauler" -> new Hauler(options == null ? "" : options.text(name, ""));
            default -> {
                place.error("there is no job called '" + name + "'." + Suggest.closest(name, TYPES) + " Available: " + String.join(", ", TYPES));
                yield null;
            }
        };
    }
}
