package com.example.mobwright.mob;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.model.ModelFiles;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Reads every .yml file in config/mobwright/mobs. */
public final class MobLoader {
    /** @param keptOld mobs whose new version was broken, so the previous one is still in use */
    public record Result(Map<String, MobDefinition> mobs, List<Problems.Problem> problems, List<String> keptOld) {}

    /**
     * @param previous the mobs in use now. If a mob has a mistake in it, its previous version is kept,
     *                 so a typo doesn't make it vanish from a running world.
     */
    public static Result load(Path folder, HolderLookup.Provider registries, ModelFiles models,
                              Map<String, MobDefinition> previous) {
        Problems problems = new Problems();
        GameLookup lookup = new GameLookup(registries);
        Map<String, MobDefinition> mobs = new TreeMap<>();
        List<String> keptOld = new ArrayList<>();
        Map<String, String> fileOf = new LinkedHashMap<>();

        for (Path path : yamlFiles(folder, problems)) {
            String file = folder.relativize(path).toString().replace('\\', '/');
            ConfigNode root = read(path, file, problems);
            if (root == null) {
                for (MobDefinition old : previous.values()) {
                    if (old.file().equals(file) && mobs.putIfAbsent(old.id(), old) == null) keptOld.add(old.id());
                }
                continue;
            }
            for (String id : root.keys()) {
                ConfigNode node = root.get(id);
                if (!id.matches("[a-z0-9_-]+")) {
                    node.error("mob ids can only use small letters, numbers, _ and -");
                    continue;
                }
                String otherFile = fileOf.putIfAbsent(id, file);
                if (otherFile != null) {
                    node.error("there is already a mob called '" + id + "' in " + otherFile);
                    continue;
                }
                long errorsBefore = problems.errorCount();
                MobDefinition mob = MobDefinition.parse(id, node, lookup);
                if (mob != null && problems.errorCount() == errorsBefore) {
                    mobs.put(id, mob);
                    if (mob.model() != null) checkModel(node.get("model"), mob.model(), models);
                } else if (previous.containsKey(id)) {
                    mobs.put(id, previous.get(id));
                    keptOld.add(id);
                }
            }
        }

        for (GameLookup.MobReference reference : lookup.mobReferences()) {
            if (mobs.containsKey(reference.id())) continue;
            ResourceLocation vanilla = ResourceLocation.tryParse(reference.id());
            if (vanilla != null && BuiltInRegistries.ENTITY_TYPE.containsKey(vanilla)) continue;
            reference.node().warn("there is no mob called '" + reference.id() + "'." + Suggest.closest(reference.id(), mobs.keySet()));
        }
        return new Result(Map.copyOf(mobs), problems.all(), List.copyOf(keptOld));
    }

    private static void checkModel(ConfigNode node, String model, ModelFiles models) {
        if (models.hasModel(model)) return;
        node.warn(models.hasUnexported(model)
                ? model + ".bbmodel is a Blockbench project. Export it first: File > Export > Export Bedrock Geometry"
                : "there is no " + model + ".geo.json in config/mobwright/models, so it will look like its base mob");
    }

    private static List<Path> yamlFiles(Path folder, Problems problems) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().matches(".*\\.ya?ml"))
                    .sorted().toList();
        } catch (IOException e) {
            problems.error(folder.getFileName().toString(), 0, "", "can't read this folder: " + e.getMessage());
            return List.of();
        }
    }

    private static ConfigNode read(Path path, String file, Problems problems) {
        try {
            String text = Files.readString(path);
            // Notepad sometimes puts an invisible marker at the start of the file.
            return ConfigNode.parseFile(file, text.startsWith("﻿") ? text.substring(1) : text, problems);
        } catch (CharacterCodingException e) {
            problems.error(file, 0, "", "save this file as UTF-8 (in Notepad: File > Save as > Encoding)");
        } catch (IOException e) {
            problems.error(file, 0, "", "can't read this file: " + e.getMessage());
        }
        return null;
    }

    private MobLoader() {}
}
