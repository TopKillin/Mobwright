package com.example.mobwright.work;

import com.example.mobwright.item.CustomItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/** Something that has to be done once. It's on the {@link TaskBoard} until it's finished. */
public abstract sealed class Task permits BuildTask, Task.Dig, Task.Bring {
    int number;
    /** Why it can't go on right now. Null if all is well. Not saved. */
    @Nullable String problem;

    /** How players call it in commands. */
    public int number() { return number; }

    @Nullable
    public String problem() { return problem; }

    public abstract BlockPos pos();

    /** Like "dig 120 blocks". */
    public abstract String describe(ServerLevel level);

    /** True if someone with this job works on it. */
    abstract boolean isFor(Job job);

    /** The next bit of work. Null if there's none for this worker. Then either {@link #problem} says why, or others are doing the rest. */
    @Nullable
    abstract Work next(Worker worker);

    /** True if it still needs some of these, so a worker shouldn't put them away. */
    boolean needs(ItemStack stack) { return false; }

    void finish(Worker worker) { TaskBoard.of(worker.level()).remove(number); }

    abstract void save(CompoundTag tag, HolderLookup.Provider registries);

    /** Null if it's something from another version of the mod. */
    @Nullable
    static Task read(CompoundTag tag, HolderLookup.Provider registries) {
        return switch (tag.getString("type")) {
            case "build" -> BuildTask.read(tag);
            case "dig" -> new Dig(BoundingBox.fromCorners(BlockPos.of(tag.getLong("from")), BlockPos.of(tag.getLong("to"))));
            case "bring" -> ItemStack.parse(registries, tag.getCompound("item"))
                    .map(item -> new Bring(item, tag.getInt("amount"), BlockPos.of(tag.getLong("pos")))).orElse(null);
            default -> null;
        };
    }

    // ------------------------------------------------------------------ dig

    /** Miners take away everything between two corners, from the top down. What can't be broken stays. */
    public static final class Dig extends Task {
        private final BoundingBox box;

        public Dig(BoundingBox box) { this.box = box; }

        @Override
        public BlockPos pos() { return box.getCenter(); }

        @Override
        public String describe(ServerLevel level) {
            return "dig from " + new BlockPos(box.minX(), box.minY(), box.minZ()).toShortString() + " to " + new BlockPos(box.maxX(), box.maxY(), box.maxZ()).toShortString();
        }

        @Override
        boolean isFor(Job job) { return job instanceof Job.Miner; }

        @Override
        @Nullable
        Work next(Worker worker) {
            ServerLevel level = worker.level();
            problem = null;
            boolean done = true;
            for (int y = box.maxY(); y >= box.minY(); y--) {
                BlockPos closest = null;
                for (BlockPos pos : BlockPos.betweenClosed(box.minX(), y, box.minZ(), box.maxX(), y, box.maxZ())) {
                    if (!level.isLoaded(pos)) {
                        done = false;
                        continue;
                    }
                    if (!isDiggable(worker, pos)) continue;
                    done = false;
                    if (worker.isFree(pos) && (closest == null || pos.distSqr(worker.npc.blockPosition()) < closest.distSqr(worker.npc.blockPosition()))) {
                        closest = pos.immutable();
                    }
                }
                if (closest == null) continue;
                BlockPos pos = closest;
                return Work.at(pos, worker.ticksToBreak(pos, level.getBlockState(pos)), true, () -> isDiggable(worker, pos), () -> worker.breakBlock(pos),
                        "I'm digging.").asImportant();
            }
            if (done) finish(worker);
            return null;
        }

        private static boolean isDiggable(Worker worker, BlockPos pos) {
            BlockState state = worker.level().getBlockState(pos);
            return !state.isAir() && worker.canBreak(pos, state) && Job.Miner.isSafe(worker.level(), pos);
        }

        @Override
        void save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("type", "dig");
            tag.putLong("from", new BlockPos(box.minX(), box.minY(), box.minZ()).asLong());
            tag.putLong("to", new BlockPos(box.maxX(), box.maxY(), box.maxZ()).asLong());
        }
    }

    // ------------------------------------------------------------------ bring

    /** Haulers bring things from their storage to this chest. */
    public static final class Bring extends Task {
        private static final int AT_ONCE = 256;
        private final ItemStack item;
        private final Predicate<ItemStack> wanted;
        private final BlockPos chest;
        private int amount;

        public Bring(ItemStack item, int amount, BlockPos chest) {
            this.item = item.copyWithCount(1);
            this.wanted = CustomItems.like(this.item);
            this.amount = amount;
            this.chest = chest;
        }

        @Override
        public BlockPos pos() { return chest; }

        @Override
        public String describe(ServerLevel level) { return "bring " + amount + " " + item.getHoverName().getString() + " to " + chest.toShortString(); }

        @Override
        boolean isFor(Job job) { return job instanceof Job.Hauler; }

        @Override
        boolean needs(ItemStack stack) { return wanted.test(stack); }

        @Override
        @Nullable
        Work next(Worker worker) {
            problem = null;
            if (!worker.level().isLoaded(chest)) return null;
            Storage.Chest target = Storage.at(worker.level(), chest);
            if (target == null) {
                problem = "I can't find the chest at " + chest.toShortString() + ".";
            } else if (!target.hasRoomFor(item)) {
                problem = "The chest at " + chest.toShortString() + " is full.";
            } else if (worker.count(wanted) == 0) {
                Work work = worker.fetch(wanted, Math.min(amount, AT_ONCE), chest, "I'm getting " + item.getHoverName().getString() + ".");
                if (work == null) problem = "I need " + amount + " more " + item.getHoverName().getString() + ".";
                return work;
            } else {
                return worker.visit(target, () -> unload(worker, target), "I'm bringing " + item.getHoverName().getString() + ".");
            }
            return null;
        }

        private void unload(Worker worker, Storage.Chest target) {
            int bringing = Math.min(amount, worker.count(wanted));
            int brought = 0;
            while (brought < bringing) {
                int now = Math.min(item.getMaxStackSize(), bringing - brought);
                int put = now - target.put(item.copyWithCount(now)).getCount();
                if (put == 0) break;
                brought += put;
            }
            worker.use(wanted, brought);
            amount -= brought;
            if (amount <= 0) finish(worker);
            else TaskBoard.of(worker.level()).setDirty();
        }

        @Override
        void save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("type", "bring");
            tag.put("item", item.save(registries));
            tag.putInt("amount", amount);
            tag.putLong("pos", chest.asLong());
        }
    }
}
