package com.example.mobwright.model;

import com.example.mobwright.MobwrightMod;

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
 *
 * @param resources  path inside the game's resources (like "geo/ember_brute.geo.json") to the real file
 * @param unexported names of .bbmodel project files, which the game can't read
 */
public record ModelFiles(Map<String, Path> resources, Set<String> unexported) {

    public static String geometryPath(String model) { return "geo/" + model + ".geo.json"; }
    public static String animationPath(String model) { return "animations/" + model + ".animation.json"; }
    public static String texturePath(String model) { return "textures/entity/" + model + ".png"; }

    public boolean hasModel(String name) { return resources.containsKey(geometryPath(name)); }
    public boolean hasUnexported(String name) { return unexported.contains(name); }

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
