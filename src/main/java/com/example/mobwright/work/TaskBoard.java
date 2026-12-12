package com.example.mobwright.work;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** What has to be done in one dimension of one world. Any worker with the right job that lives close enough helps. Saved in the world's data folder. */
public final class TaskBoard extends SavedData {
    private final List<Task> tasks = new ArrayList<>();
    private int lastNumber;

    public static TaskBoard of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(TaskBoard::new, TaskBoard::read), "mobwright_tasks");
    }

    /** The oldest first. */
    public List<Task> tasks() { return tasks; }

    public void add(Task task) {
        task.number = ++lastNumber;
        tasks.add(task);
        setDirty();
    }

    /** Returns the task that was removed, or null if there's none with this number. */
    @Nullable
    public Task remove(int number) {
        for (Task task : tasks) {
            if (task.number() != number) continue;
            tasks.remove(task);
            setDirty();
            return task;
        }
        return null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Task task : tasks) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("number", task.number());
            task.save(entry, registries);
            list.add(entry);
        }
        tag.put("tasks", list);
        tag.putInt("lastNumber", lastNumber);
        return tag;
    }

    public static TaskBoard read(CompoundTag tag, HolderLookup.Provider registries) {
        TaskBoard board = new TaskBoard();
        board.lastNumber = tag.getInt("lastNumber");
        for (Tag each : tag.getList("tasks", Tag.TAG_COMPOUND)) {
            Task task = Task.read((CompoundTag) each, registries);
            if (task == null) continue;
            task.number = ((CompoundTag) each).getInt("number");
            board.tasks.add(task);
        }
        return board;
    }
}
