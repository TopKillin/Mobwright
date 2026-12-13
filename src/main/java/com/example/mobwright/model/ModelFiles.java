package com.example.mobwright.model;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * What's in config/mobwright/models. Files belong together by name:
 * <pre>
 * ember_brute.geo.json         the shape      (required)
 * ember_brute.png              the texture    (required)
 * ember_brute.animation.json   the animations (optional)
 * </pre>
 * Subfolders are fine. Capital letters and spaces are tolerated: "Ember Brute.png" counts as "ember_brute".
 */
public final class ModelFiles {
    public static final ModelFiles NONE = new ModelFiles(Map.of(), Set.of());

    private final Map<String, Path> resources;
    private final Set<String> unexported;
    /** Only read when someone asks. Null for files we can't read. */
    private final Map<String, ModelInfo> infos = new HashMap<>();

    private ModelFiles(Map<String, Path> resources, Set<String> unexported) {
        this.resources = resources;
        this.unexported = unexported;
    }

    /** From the path inside the game's resources (like "geo/ember_brute.geo.json") to the real file. */
    public Map<String, Path> resources() { return resources; }

    public static String geometryPath(String model) { return "geo/" + model + ".geo.json"; }
    public static String animationPath(String model) { return "animations/" + model + ".animation.json"; }
    public static String texturePath(String model) { return "textures/entity/" + model + ".png"; }

    public boolean hasModel(String name) { return resources.containsKey(geometryPath(name)); }

    /** The bones and animations of a model, or null if it isn't there or can't be read. */
    @Nullable
    public ModelInfo info(String name) {
        if (!infos.containsKey(name)) {
            ModelInfo info = null;
            if (hasModel(name)) {
                try {
                    info = ModelInfo.read(resources.get(geometryPath(name)), resources.get(animationPath(name)));
                } catch (IOException e) {
                    MobwrightMod.LOGGER.warn("Can't read the model {}", name, e);
                }
            }
            infos.put(name, info);
        }
        return infos.get(name);
    }

    /** Notes what's wrong with a model on the option that asks for it. */
    @Nullable
    public ModelInfo check(ConfigNode node, String name) {
        ModelInfo info = info(name);
        if (unexported.contains(name) && !hasModel(name)) {
            node.warn(name + ".bbmodel is a Blockbench project. Export it first: File > Export > Export Bedrock Geometry");
        } else if (!hasModel(name)) {
            List<String> all = resources.keySet().stream().filter(path -> path.startsWith("geo/")).map(path -> strip(path.substring(4), ".geo.json")).toList();
            node.warn("there is no " + name + ".geo.json in config/mobwright/models, so the model won't show." + Suggest.closest(name, all));
        } else if (info == null) {
            node.warn("can't read " + name + ".geo.json or its .animation.json. Export them from Blockbench again");
        } else if (!resources.containsKey(texturePath(name))) {
            node.warn("there is no " + name + ".png in config/mobwright/models, so the model has no texture");
        }
        return info;
    }

    public static ModelFiles scan(Path folder) {
        Map<String, Path> resources = new HashMap<>();
        Set<String> unexported = new HashSet<>();
        if (!Files.isDirectory(folder)) return new ModelFiles(resources, unexported);
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't read the model folder {}", folder, e);
            return new ModelFiles(resources, unexported);
        }
        for (Path file : files) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT).replace(' ', '_');
            if (name.endsWith(".bbmodel")) {
                unexported.add(strip(name, ".bbmodel"));
                continue;
            }
            String path = resourcePath(name);
            if (path == null) continue;
            if (!path.matches("[a-z0-9_./-]+")) {
                MobwrightMod.LOGGER.warn("Skipped model file {}: use only letters, numbers, _ and - in its name", file);
                continue;
            }
            Path other = resources.putIfAbsent(path, file);
            if (other != null) MobwrightMod.LOGGER.warn("Skipped model file {}: {} has the same name", file, other);
        }
        return new ModelFiles(resources, unexported);
    }

    @Nullable
    private static String resourcePath(String name) {
        if (name.endsWith(".geo.json")) return geometryPath(strip(name, ".geo.json"));
        if (name.endsWith(".animation.json")) return animationPath(strip(name, ".animation.json"));
        if (name.endsWith(".animations.json")) return animationPath(strip(name, ".animations.json"));
        if (name.endsWith(".png")) return texturePath(strip(name, ".png"));
        return null;
    }

    private static String strip(String name, String ending) {
        return name.substring(0, name.length() - ending.length());
    }
}
