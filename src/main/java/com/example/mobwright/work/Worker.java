package com.example.mobwright.work;

import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.npc.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/** The working side of an NPC: what it carries, and deciding what to do next. Walking there and doing it is {@link WorkGoal}. */
public final class Worker {
    private static final int SLOTS = 18;
    /** It goes to the chest when fewer pockets than this are free. */
    private static final int FREE_SLOTS = 3;
    private static final int AVOID_TICKS = 20 * 60;
    /** How far away from home a task can be. */
    private static final int TASK_RANGE = 64;

    /** What everyone is busy with, so two workers don't do the same thing. */
    private static final Map<NpcEntity, BlockPos> BUSY = new WeakHashMap<>();

    final NpcEntity npc;
    private final SimpleContainer bags = new SimpleContainer(SLOTS);
    /** Places it couldn't reach, and until when it doesn't try again. */
    private final Map<BlockPos, Long> avoid = new HashMap<>();
    private String status = "I haven't started yet.";

    public Worker(NpcEntity npc) { this.npc = npc; }

    // ------------------------------------------------------------------ about itself

    /** Null if it isn't a worker. */
    @Nullable
    Role.Worker job() { return npc.role() instanceof Role.Worker job && npc.home() != null ? job : null; }

    ServerLevel level() { return (ServerLevel) npc.level(); }

    BlockPos home() { return npc.home(); }

    int range() { return job().range(); }

    /** True while it's walking to some work or doing it. */
    public boolean isBusy() { return BUSY.containsKey(npc); }

    /** What it says when you ask how the work is going. */
    public String status() { return status; }

    /** Changes what it answers when asked how the work is going. Also for mods that steer it. */
    public void say(String status) { this.status = status; }

    boolean isWorkTime() {
        Boolean night = job().night();
        if (night == null || night == level().isNight()) return true;
        say(night ? "I work at night." : "I work by day.");
        return false;
    }

    boolean isInRange(BlockPos pos) { return Storage.distance(pos, home()) <= range(); }

    private boolean isAvoided(BlockPos pos) { return avoid.getOrDefault(pos, 0L) > level().getGameTime(); }

    /** False for places it couldn't get to, and where somebody else is busy. */
    boolean isFree(BlockPos pos) {
        if (isAvoided(pos)) return false;
        for (Map.Entry<NpcEntity, BlockPos> other : BUSY.entrySet()) {
            if (other.getKey() != npc && other.getValue().equals(pos) && other.getKey().level() == npc.level() && !other.getKey().isRemoved()) return false;
        }
        return true;
    }

    /** Doesn't try this place again for a while. */
    void avoid(BlockPos pos, int ticks) { avoid.put(pos.immutable(), level().getGameTime() + ticks); }

    void avoid(BlockPos pos) { avoid(pos, AVOID_TICKS); }

    void setBusyWith(@Nullable BlockPos pos) {
        if (pos == null) BUSY.remove(npc);
        else BUSY.put(npc, pos);
    }

    // ------------------------------------------------------------------ what it carries

    public SimpleContainer bags() { return bags; }

    public ListTag save(HolderLookup.Provider registries) { return bags.createTag(registries); }

    public void load(ListTag tag, HolderLookup.Provider registries) {
        bags.clearContent();
        bags.fromTag(tag, registries);
    }

    public void dropEverything() {
        if (!bags.isEmpty()) Containers.dropContents(npc.level(), npc, bags);
        bags.clearContent();
    }

    int count(Predicate<ItemStack> wanted) {
        int count = 0;
        for (ItemStack stack : bags.getItems()) if (!stack.isEmpty() && wanted.test(stack)) count += stack.getCount();
        return count;
    }

    /** Uses up this many. Only call it when it has them. */
    void use(Predicate<ItemStack> wanted, int amount) {
        for (int i = 0; i < bags.getContainerSize() && amount > 0; i++) {
            if (bags.getItem(i).isEmpty() || !wanted.test(bags.getItem(i))) continue;
            amount -= bags.removeItem(i, amount).getCount();
        }
    }

    /** What doesn't fit falls on the ground. */
    void collect(List<ItemStack> stacks, BlockPos from) {
        for (ItemStack stack : stacks) {
            ItemStack rest = bags.addItem(stack);
            if (!rest.isEmpty()) Block.popResource(level(), from, rest);
        }
    }

    private boolean isFull() { return bags.getItems().stream().filter(ItemStack::isEmpty).count() < FREE_SLOTS; }

    // ------------------------------------------------------------------ deciding

    /** The next thing to do. Null if there's nothing, and then {@link #status} says why. */
    @Nullable
    Work next() {
        avoid.values().removeIf(until -> until <= level().getGameTime());
        List<Task> tasks = tasks();
        if (isFull()) {
            Work work = deliver(tasks);
            if (work != null) return work;
            String name = job().storage();
            // When it's all for a task, going on is what makes room.
            if (bags.getItems().stream().anyMatch(stack -> !stack.isEmpty() && spare(stack, tasks) > 0)) {
                say(name.isEmpty() ? "My bags are full, and I can't find a chest with room." : "My bags are full, and there's no room in a chest called \"" + name + "\".");
                return null;
            }
        }
        String problem = null;
        for (Task task : tasks) {
            Work work = task.next(this);
            if (work != null) return work;
            if (problem == null) problem = task.problem();
        }
        for (Job job : job().jobs()) {
            Work work = job.find(this);
            if (work != null) return work;
        }
        Work work = deliver(tasks);
        if (work != null) return work;
        say(problem != null ? problem : "There's nothing to do right now.");
        return null;
    }

    /** The tasks on the board that are for this one. */
    private List<Task> tasks() {
        return TaskBoard.of(level()).tasks().stream()
                .filter(task -> Storage.distance(task.pos(), home()) <= TASK_RANGE && job().jobs().stream().anyMatch(task::isFor)).toList();
    }

    /** Where it brings things to and gets them from. */
    List<Storage.Chest> storage() {
        String name = job().storage();
        Set<String> elsewhere = new HashSet<>();
        for (Job job : job().jobs()) {
            if (job instanceof Job.Hauler hauler && !hauler.from().isEmpty()) elsewhere.add(hauler.from().toLowerCase(Locale.ROOT));
        }
        return Storage.around(level(), home(), range()).stream()
                .filter(chest -> name.isEmpty() ? !elsewhere.contains(chest.name().toLowerCase(Locale.ROOT)) : chest.name().equalsIgnoreCase(name))
                .filter(chest -> !isAvoided(chest.pos())).toList();
    }

    /** How many of this stack it doesn't need itself. */
    private int spare(ItemStack stack, List<Task> tasks) {
        if (tasks.stream().anyMatch(task -> task.needs(stack))) return 0;
        int keep = job().jobs().stream().mapToInt(job -> job.keeps(stack)).max().orElse(0);
        return keep == 0 ? stack.getCount() : Math.min(stack.getCount(), count(other -> ItemStack.isSameItemSameComponents(stack, other)) - keep);
    }

    @Nullable
    private Work deliver(List<Task> tasks) {
        List<Storage.Chest> chests = null;
        for (ItemStack stack : bags.getItems()) {
            if (stack.isEmpty() || spare(stack, tasks) <= 0) continue;
            if (chests == null) chests = storage();
            for (Storage.Chest chest : chests) {
                if (chest.hasRoomFor(stack)) return visit(chest, () -> putAway(chest, tasks), "I'm bringing things to the chest.");
            }
        }
        return null;
    }

    private void putAway(Storage.Chest chest, List<Task> tasks) {
        for (int i = 0; i < bags.getContainerSize(); i++) {
            ItemStack stack = bags.getItem(i);
            int spare = stack.isEmpty() ? 0 : spare(stack, tasks);
            if (spare <= 0) continue;
            ItemStack rest = chest.put(stack.copyWithCount(spare));
            bags.removeItem(i, spare - rest.getCount());
        }
    }

    Work visit(Storage.Chest chest, Runnable act, String about) {
        return Work.at(chest.pos(), 12, false, () -> chest.items() != null, act, about).asImportant();
    }

    /** Walks to the storage and gets up to this many. Null if there are none. */
    @Nullable
    Work fetch(Predicate<ItemStack> wanted, int amount, @Nullable BlockPos notFrom, String about) {
        for (Storage.Chest chest : storage()) {
            if (chest.pos().equals(notFrom) || !chest.has(wanted)) continue;
            return visit(chest, () -> {
                for (int left = amount; left > 0; ) {
                    ItemStack taken = chest.take(wanted, left);
                    if (taken.isEmpty()) break;
                    left -= taken.getCount();
                    ItemStack rest = bags.addItem(taken);
                    if (rest.isEmpty()) continue;
                    collect(List.of(chest.put(rest)), npc.blockPosition());
                    break;
                }
            }, about);
        }
        return null;
    }

    // ------------------------------------------------------------------ breaking blocks

    private static boolean works(ItemStack tool, BlockState state) {
        return tool.getDestroySpeed(state) > 1 && (!state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state));
    }

    /** What's in its hand, if that works. Otherwise something made of iron that we don't see. */
    private ItemStack toolFor(BlockState state) {
        ItemStack held = npc.getMainHandItem();
        if (works(held, state)) return held;
        for (ItemStack tool : List.of(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_AXE), new ItemStack(Items.IRON_SHOVEL))) {
            if (works(tool, state)) return tool;
        }
        return held;
    }

    /** False for bedrock, for blocks with something inside, and for what needs a better tool. */
    boolean canBreak(BlockPos pos, BlockState state) {
        if (state.isAir() || state.getDestroySpeed(level(), pos) < 0 || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        return !state.requiresCorrectToolForDrops() || toolFor(state).isCorrectToolForDrops(state);
    }

    /** About as long as a player would need. */
    int ticksToBreak(BlockPos pos, BlockState state) {
        return Math.clamp(Math.round(state.getDestroySpeed(level(), pos) * 30 / Math.max(1, toolFor(state).getDestroySpeed(state))), 4, 200);
    }

    /** Breaks it and keeps what comes out. Returns false if another mod protects this place. */
    boolean breakBlock(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        if (!EventHooks.onEntityDestroyBlock(npc, pos, state)) {
            avoid(pos);
            return false;
        }
        List<ItemStack> drops = Block.getDrops(state, level(), pos, level().getBlockEntity(pos), npc, toolFor(state));
        level().destroyBlock(pos, false, npc);
        collect(drops, pos);
        return true;
    }

    /** Places one block, or the two halves of a door or bed. Returns false if someone stands there or another mod doesn't allow it. */
    boolean placeBlocks(Map<BlockPos, BlockState> blocks) {
        BlockPos first = blocks.keySet().iterator().next();
        for (Map.Entry<BlockPos, BlockState> each : blocks.entrySet()) {
            VoxelShape shape = each.getValue().getCollisionShape(level(), each.getKey());
            if (shape.isEmpty()) continue;
            AABB space = shape.bounds().move(each.getKey());
            if (!level().getBlockState(each.getKey()).canBeReplaced()
                    || !level().getEntitiesOfClass(LivingEntity.class, space, other -> other != npc && other.isAlive()).isEmpty()) {
                blocks.keySet().forEach(pos -> avoid(pos, 60));
                return false;
            }
        }
        List<BlockSnapshot> before = new ArrayList<>();
        blocks.forEach((pos, state) -> before.add(BlockSnapshot.create(level().dimension(), level(), pos)));
        // Without telling the neighbours at first, or half a door would fall over.
        blocks.forEach((pos, state) -> level().setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        for (BlockSnapshot snapshot : before) {
            if (!EventHooks.onBlockPlace(npc, snapshot, Direction.UP)) continue;
            before.forEach(each -> each.restore(Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            avoid(first);
            return false;
        }
        blocks.forEach((pos, state) -> {
            state.updateNeighbourShapes(level(), pos, Block.UPDATE_ALL);
            level().blockUpdated(pos, state.getBlock());
        });
        BlockState state = blocks.get(first);
        SoundType sound = state.getSoundType(level(), first, npc);
        level().playSound(null, first, sound.getPlaceSound(), npc.getSoundSource(), (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
        if (!level().noCollision(npc)) climbOut();
        return true;
    }

    /** It just built something where it stood. */
    private void climbOut() {
        for (int up = 1; up <= 3; up++) {
            Vec3 spot = new Vec3(npc.getX(), npc.getBlockY() + up, npc.getZ());
            if (!level().noCollision(npc, npc.getDimensions(npc.getPose()).makeBoundingBox(spot))) continue;
            npc.appearAt(spot);
            return;
        }
        npc.appearAt(Vec3.atBottomCenterOf(home()));
    }
}
