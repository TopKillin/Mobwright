package com.example.mobwright.work;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.Mobs;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The buildings in config/mobwright/buildings. They are in the game's own structure format, so those made with a
 * structure block work too. Only the blocks count, not what's inside of them.
 */
public final class Buildings {
    /** @param blocks by their place, counted from the lowest north-west corner. Air is in here too */
    record Building(Vec3i size, Map<BlockPos, BlockState> blocks) {}

    /** How long a side can be. */
    public static final int MAX_SIZE = 64;
    private static final String ENDING = ".nbt";

    private static final Map<String, Building> LOADED = new HashMap<>();

    private static Path folder() { return Mobs.folder().resolve("buildings"); }

    /** Looks at the files again the next time a building is needed. */
    public static void forget() { LOADED.clear(); }

    public static boolean isGoodName(String name) { return name.matches("[a-z0-9_-]+"); }

    public static List<String> names() { return names(Mobs.folder()); }

    /** @param config normally config/mobwright */
    public static List<String> names(Path config) {
        Path folder = config.resolve("buildings");
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(ENDING))
                    .map(name -> name.substring(0, name.length() - ENDING.length())).sorted().toList();
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Couldn't look into {}", folder, e);
            return List.of();
        }
    }

    /** Null if there's no such building, or its file is broken. */
    @Nullable
    static Building get(String name) {
        if (LOADED.containsKey(name)) return LOADED.get(name);
        Building building = null;
        Path file = folder().resolve(name + ENDING);
        if (isGoodName(name) && Files.exists(file)) {
            try {
                building = read(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
            } catch (Exception e) {
                MobwrightMod.LOGGER.error("Couldn't read the building {}", file, e);
            }
        }
        LOADED.put(name, building);
        return building;
    }

    private static Building read(CompoundTag tag) {
        tag = DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, NbtUtils.getDataVersion(tag, 500));
        // Some have several versions of the same building, made of different blocks. We take the first.
        ListTag palette = tag.contains("palettes", Tag.TAG_LIST) ? tag.getList("palettes", Tag.TAG_LIST).getList(0) : tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> states = new ArrayList<>();
        for (Tag state : palette) states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) state));
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (Tag each : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) each;
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            BlockState state = states.get(block.getInt("state"));
            if (state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK) || state.is(Blocks.JIGSAW)) continue;
            blocks.put(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), state);
        }
        ListTag size = tag.getList("size", Tag.TAG_INT);
        return new Building(new Vec3i(size.getInt(0), size.getInt(1), size.getInt(2)), blocks);
    }

    /** Copies a part of the world into a file. What's inside of chests and written on signs isn't saved. */
    public static void save(ServerLevel level, String name, BoundingBox box) throws IOException {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, new BlockPos(box.minX(), box.minY(), box.minZ()), box.getLength().offset(1, 1, 1), false, Blocks.STRUCTURE_VOID);
        CompoundTag tag = template.save(new CompoundTag());
        for (Tag block : tag.getList("blocks", Tag.TAG_COMPOUND)) ((CompoundTag) block).remove("nbt");
        tag.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        Files.createDirectories(folder());
        NbtIo.writeCompressed(tag, folder().resolve(name + ENDING));
        LOADED.remove(name);
    }

    private Buildings() {}
}
