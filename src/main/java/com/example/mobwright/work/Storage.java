package com.example.mobwright.work;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Finding chests, barrels and shulker boxes, and moving things in and out. Also those of other mods. */
final class Storage {
    /** @param name what a player wrote on it in an anvil, or empty */
    record Chest(ServerLevel level, BlockPos pos, String name) {
        /** Asked again every time, because it can be broken in the meantime. Null if it's gone. */
        @Nullable
        IItemHandler items() { return handlerAt(level, pos); }

        boolean has(Predicate<ItemStack> wanted) { return count(wanted) > 0; }

        int count(Predicate<ItemStack> wanted) {
            IItemHandler items = items();
            int count = 0;
            for (int i = 0; items != null && i < items.getSlots(); i++) {
                ItemStack stack = items.getStackInSlot(i);
                if (!stack.isEmpty() && wanted.test(stack)) count += stack.getCount();
            }
            return count;
        }

        boolean hasRoomFor(ItemStack stack) {
            IItemHandler items = items();
            return items != null && ItemHandlerHelper.insertItemStacked(items, stack.copy(), true).getCount() < stack.getCount();
        }

        /** Returns what didn't fit. */
        ItemStack put(ItemStack stack) {
            IItemHandler items = items();
            return items == null ? stack : ItemHandlerHelper.insertItemStacked(items, stack, false);
        }

        /** Takes one stack of at most this many. Empty if there are none. */
        ItemStack take(Predicate<ItemStack> wanted, int amount) {
            IItemHandler items = items();
            for (int i = 0; items != null && i < items.getSlots(); i++) {
                ItemStack there = items.getStackInSlot(i);
                if (there.isEmpty() || !wanted.test(there)) continue;
                ItemStack taken = items.extractItem(i, amount, false);
                if (!taken.isEmpty()) return taken;
            }
            return ItemStack.EMPTY;
        }

        void showOpen(boolean open) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock) level.blockEvent(pos, state.getBlock(), 1, open ? 1 : 0);
        }
    }

    @Nullable
    private static IItemHandler handlerAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(Tags.Blocks.CHESTS) && !state.is(Tags.Blocks.BARRELS) && !state.is(BlockTags.SHULKER_BOXES)) return null;
        // A dungeon chest nobody has opened yet. Looking inside would decide what's in it.
        if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest && chest.getLootTable() != null) return null;
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
    }

    @Nullable
    static Chest at(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null || handlerAt(level, pos) == null) return null;
        String name = entity instanceof Nameable named && named.hasCustomName() ? named.getCustomName().getString() : "";
        return new Chest(level, pos.immutable(), name);
    }

    /** The longest of the three ways, so everything up to 16 is a box. */
    static int distance(BlockPos a, BlockPos b) {
        return Math.max(Math.abs(a.getX() - b.getX()), Math.max(Math.abs(a.getY() - b.getY()), Math.abs(a.getZ() - b.getZ())));
    }

    /** All of them around here, the closest first. */
    static List<Chest> around(ServerLevel level, BlockPos center, int range) {
        List<Chest> found = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(center.getX() - range); x <= SectionPos.blockToSectionCoord(center.getX() + range); x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - range); z <= SectionPos.blockToSectionCoord(center.getZ() + range); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockPos pos : List.copyOf(chunk.getBlockEntities().keySet())) {
                    Chest chest = distance(pos, center) > range ? null : at(level, pos);
                    if (chest != null) found.add(chest);
                }
            }
        }
        found.sort(Comparator.comparingDouble(chest -> chest.pos().distSqr(center)));
        return found;
    }

    private Storage() {}
}
