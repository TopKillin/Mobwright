package com.example.mobwright.work;

import com.example.mobwright.item.CustomItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builders make a building from config/mobwright/buildings, block by block. First they clear away earth, stone and plants that are in
 * the way. They never break anything that looks like somebody made it.
 */
public final class BuildTask extends Task {
    /**
     * One block of the plan.
     *
     * @param state air if this place should be empty
     * @param item  what it costs. Null if it's free
     */
    private record Step(BlockPos pos, BlockState state, @Nullable Item item, int amount) {}

    private static final List<IntegerProperty> COUNTS = List.of(CandleBlock.CANDLES, SeaPickleBlock.PICKLES, TurtleEggBlock.EGGS, SnowLayerBlock.LAYERS);

    private final String building;
    private final BlockPos center;
    private final Rotation rotation;
    private final boolean materials;
    /** By the number of the step. Once done it stays done, so nobody plants the same trampled field forever. */
    private final BitSet done;
    /** How many steps the plan had, or -1. */
    private int stepsWhenSaved = -1;

    // Made from the file when it's needed.
    @Nullable private List<Step> steps;
    @Nullable private Buildings.Building madeFrom;
    private final Map<Item, Integer> missing = new HashMap<>();

    /**
     * @param center    the middle of its lowest layer
     * @param materials needs blocks from the storage. Otherwise it's free
     */
    public BuildTask(String building, BlockPos center, Rotation rotation, boolean materials) { this(building, center, rotation, materials, new BitSet()); }

    private BuildTask(String building, BlockPos center, Rotation rotation, boolean materials, BitSet done) {
        this.building = building;
        this.center = center.immutable();
        this.rotation = rotation;
        this.materials = materials;
        this.done = done;
    }

    /** @param degrees 0, 90, 180 or 270 */
    public static Rotation turn(int degrees) { return Rotation.values()[degrees / 90]; }

    @Override
    public BlockPos pos() { return center; }

    @Override
    public String describe(ServerLevel level) {
        return "build " + building + " at " + center.toShortString() + (load() ? ", " + done.cardinality() * 100 / Math.max(1, steps.size()) + "% done" : "");
    }

    @Override
    boolean isFor(Job job) { return job instanceof Job.Builder; }

    /** Null if there's no such building. */
    @Nullable
    public BoundingBox box() {
        Buildings.Building plan = Buildings.get(building);
        return plan == null ? null : boxOf(plan);
    }

    private BoundingBox boxOf(Buildings.Building plan) {
        boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        int x = turned ? plan.size().getZ() : plan.size().getX();
        int z = turned ? plan.size().getX() : plan.size().getZ();
        BlockPos corner = center.offset(-(x / 2), 0, -(z / 2));
        return BoundingBox.fromCorners(corner, corner.offset(x - 1, plan.size().getY() - 1, z - 1));
    }

    /** Shows everyone nearby where it will be. */
    public void showOutline(ServerLevel level) {
        BoundingBox box = box();
        if (box == null) return;
        int[] x = {box.minX(), box.maxX() + 1};
        int[] y = {box.minY(), box.maxY() + 1};
        int[] z = {box.minZ(), box.maxZ() + 1};
        for (int a : new int[]{0, 1}) {
            for (int b : new int[]{0, 1}) {
                for (double i = x[0]; i <= x[1]; i += 0.5) level.sendParticles(ParticleTypes.END_ROD, i, y[a], z[b], 1, 0, 0, 0, 0);
                for (double i = y[0]; i <= y[1]; i += 0.5) level.sendParticles(ParticleTypes.END_ROD, x[a], i, z[b], 1, 0, 0, 0, 0);
                for (double i = z[0]; i <= z[1]; i += 0.5) level.sendParticles(ParticleTypes.END_ROD, x[a], y[b], i, 1, 0, 0, 0, 0);
            }
        }
    }

    public String building() { return building; }

    /** False if it's built for free. */
    public boolean needsMaterials() { return materials; }

    /**
     * The blocks it still needs, all of them, whether they're in a chest already or not. Empty if it's built for free or
     * the building is gone. For other mods that bring the blocks.
     */
    public Map<Item, Integer> missing() {
        if (!materials || !load()) return Map.of();
        Map<Item, Integer> result = new HashMap<>();
        missing.forEach((item, amount) -> { if (amount > 0) result.put(item, amount); });
        return result;
    }

    // ------------------------------------------------------------------ the plan

    /** False if the building doesn't exist any more. */
    private boolean load() {
        Buildings.Building plan = Buildings.get(building);
        if (plan == null) return false;
        if (plan == madeFrom) return true;
        madeFrom = plan;
        BoundingBox box = boxOf(plan);
        // Turning it moves it too, so it has to be moved back.
        BlockPos corner = StructureTemplate.getZeroPositionWithTransform(new BlockPos(box.minX(), box.minY(), box.minZ()), Mirror.NONE, rotation,
                plan.size().getX(), plan.size().getZ());
        List<Step> dig = new ArrayList<>();
        List<Step> build = new ArrayList<>();
        plan.blocks().forEach((at, original) -> {
            BlockState state = original.rotate(rotation);
            BlockPos pos = corner.offset(StructureTemplate.transform(at, Mirror.NONE, rotation, BlockPos.ZERO));
            if (isSecondHalf(state)) dig.add(new Step(pos, Blocks.AIR.defaultBlockState(), null, 0));
            else if (state.isAir()) dig.add(new Step(pos, state, null, 0));
            else addTo(build, pos, state);
        });
        Comparator<Step> sideways = Comparator.<Step>comparingInt(step -> step.pos().getX()).thenComparingInt(step -> step.pos().getZ());
        dig.sort(Comparator.<Step>comparingInt(step -> -step.pos().getY()).thenComparing(sideways));
        build.sort(Comparator.<Step>comparingInt(step -> step.pos().getY()).thenComparing(sideways));
        dig.addAll(build);
        steps = dig;
        // Someone changed the building. What's there already is noticed again by itself.
        if (stepsWhenSaved >= 0 && stepsWhenSaved != steps.size()) done.clear();
        stepsWhenSaved = steps.size();
        missing.clear();
        for (int i = 0; i < steps.size(); i++) if (!done.get(i) && steps.get(i).item() != null) missing.merge(steps.get(i).item(), steps.get(i).amount(), Integer::sum);
        return true;
    }

    /** The top of a door or the head of a bed. It comes together with the other half. */
    private static boolean isSecondHalf(BlockState state) {
        return state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER
                || state.getOptionalValue(BlockStateProperties.BED_PART).orElse(null) == BedPart.HEAD;
    }

    private static void addTo(List<Step> build, BlockPos pos, BlockState state) {
        if (state.is(Blocks.WATER)) {
            if (state.getFluidState().isSource()) build.add(new Step(pos, state, null, 0)); // the rest comes by itself
            return;
        }
        // Nobody can carry these, but they are made from dirt.
        Item item = state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) ? Items.DIRT : state.getBlock().asItem();
        if (item == Items.AIR) return; // lava, fire, portals...
        int amount = state.getOptionalValue(BlockStateProperties.SLAB_TYPE).orElse(null) == SlabType.DOUBLE ? 2 : 1;
        for (IntegerProperty count : COUNTS) amount = Math.max(amount, state.getOptionalValue(count).orElse(1));
        build.add(new Step(pos, state, item, amount));
    }

    private static boolean matches(BlockState there, BlockState planned) {
        if (planned.isAir()) return there.isAir();
        if (there.is(BlockTags.DIRT) && planned.is(BlockTags.DIRT)) return true; // grass comes and goes
        if (planned.hasProperty(BlockStateProperties.SLAB_TYPE)) return there == planned;
        return there.is(planned.getBlock());
    }

    /** True for what a builder may break: earth, stone and plants. */
    private static boolean isNatural(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Tags.Blocks.GRAVELS) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.SNOW) || state.is(BlockTags.LEAVES) || state.is(BlockTags.SMALL_FLOWERS)
                || state.is(BlockTags.TALL_FLOWERS) || state.is(BlockTags.SAPLINGS) || state.is(Tags.Blocks.ORES) || state.canBeReplaced();
    }

    // ------------------------------------------------------------------ working on it

    @Override
    boolean needs(ItemStack stack) {
        return materials && load() && missing.getOrDefault(stack.getItem(), 0) > 0 && CustomItems.like(new ItemStack(stack.getItem())).test(stack);
    }

    private void markDone(Worker worker, int number) {
        if (done.get(number)) return;
        done.set(number);
        Step step = steps.get(number);
        if (step.item() != null) missing.merge(step.item(), -step.amount(), Integer::sum);
        TaskBoard.of(worker.level()).setDirty();
    }

    @Override
    @Nullable
    Work next(Worker worker) {
        problem = null;
        if (!load()) {
            problem = "I don't know how to build '" + building + "'.";
            return null;
        }
        ServerLevel level = worker.level();
        Set<Item> notFound = new HashSet<>();
        String needs = null;
        String blocked = null;
        boolean othersLeft = false;
        List<Integer> hanging = new ArrayList<>();
        for (int i = done.nextClearBit(0); i < steps.size(); i = done.nextClearBit(i + 1)) {
            int number = i;
            Step step = steps.get(i);
            BlockPos pos = step.pos();
            if (!level.isLoaded(pos)) {
                othersLeft = true;
                continue;
            }
            BlockState there = level.getBlockState(pos);
            if (matches(there, step.state())) {
                markDone(worker, i);
                continue;
            }
            if (!worker.isFree(pos)) {
                othersLeft = true;
                continue;
            }
            boolean empty = step.state().isAir();
            boolean dig = empty || !there.canBeReplaced();
            if (dig && !(there.getFluidState().isEmpty() && isNatural(there) && worker.canBreak(pos, there))) {
                // Something that stands where nothing should be does no harm.
                if (empty) markDone(worker, i);
                else if (blocked == null) blocked = inTheWay(level, pos);
                continue;
            }
            // Before digging, so it doesn't leave a big hole and then wait for stone.
            if (materials && step.item() != null) {
                if (notFound.contains(step.item())) continue;
                ItemStack item = new ItemStack(step.item());
                if (worker.count(CustomItems.like(item)) < step.amount()) {
                    int wanted = Math.max(step.amount(), Math.min(item.getMaxStackSize(), missing.getOrDefault(step.item(), 0)));
                    Work work = worker.fetch(CustomItems.like(item), wanted, null, "I'm getting " + item.getHoverName().getString() + ".");
                    if (work != null) return work;
                    notFound.add(step.item());
                    if (needs == null) needs = "I need " + missing.get(step.item()) + " more " + item.getHoverName().getString() + " to build " + building + ".";
                    continue;
                }
            }
            if (dig) {
                return Work.at(pos, worker.ticksToBreak(pos, there), true, () -> level.getBlockState(pos) == there, () -> worker.breakBlock(pos),
                        "I'm making room for " + building + ".").atAnyHeight().asImportant();
            }
            if (!step.state().canSurvive(level, pos)) {
                hanging.add(i); // like a torch whose wall isn't there yet
                continue;
            }
            BlockPos taken = blocksOf(step).keySet().stream().filter(each -> !level.getBlockState(each).canBeReplaced()).findFirst().orElse(null);
            if (taken != null) {
                if (blocked == null) blocked = inTheWay(level, taken);
                continue;
            }
            return Work.at(pos, 8, false, () -> !done.get(number) && level.getBlockState(pos).canBeReplaced(), () -> place(worker, number),
                    "I'm building " + building + ".").atAnyHeight().asImportant();
        }
        problem = blocked != null ? blocked : needs;
        if (problem != null || othersLeft) return null;
        // What's still hanging in the air now always will be.
        for (int number : hanging) markDone(worker, number);
        finish(worker);
        return null;
    }

    private static String inTheWay(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock().getName().getString() + " is in the way at " + pos.toShortString() + ".";
    }

    /** Doors, beds and tall flowers are two. */
    private static Map<BlockPos, BlockState> blocksOf(Step step) {
        BlockState state = step.state();
        Map<BlockPos, BlockState> blocks = new HashMap<>(Map.of(step.pos(), state));
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            blocks.put(step.pos().above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        } else if (state.hasProperty(BlockStateProperties.BED_PART)) {
            blocks.put(step.pos().relative(state.getValue(BedBlock.FACING)), state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        }
        return blocks;
    }

    private void place(Worker worker, int number) {
        Step step = steps.get(number);
        ItemStack item = step.item() == null ? ItemStack.EMPTY : new ItemStack(step.item());
        if (materials && step.item() != null && worker.count(CustomItems.like(item)) < step.amount()) return;
        if (!worker.placeBlocks(blocksOf(step))) return;
        if (materials && step.item() != null) worker.use(CustomItems.like(item), step.amount());
        markDone(worker, number);
    }

    // ------------------------------------------------------------------ saving

    @Override
    void save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString("type", "build");
        tag.putString("building", building);
        tag.putLong("pos", center.asLong());
        tag.putString("rotation", rotation.name());
        tag.putBoolean("materials", materials);
        tag.putLongArray("done", done.toLongArray());
        tag.putInt("steps", stepsWhenSaved);
    }

    static BuildTask read(CompoundTag tag) {
        BuildTask task = new BuildTask(tag.getString("building"), BlockPos.of(tag.getLong("pos")), Rotation.valueOf(tag.getString("rotation")),
                tag.getBoolean("materials"), BitSet.valueOf(tag.getLongArray("done")));
        task.stepsWhenSaved = tag.getInt("steps");
        return task;
    }
}
