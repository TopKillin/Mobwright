package com.example.mobwright.model;

import com.example.mobwright.MobwrightMod;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The player skins in config/mobwright/skins. As with models, "Old Tom.png" counts as "old_tom".
 *
 * @param resources path inside the game's resources to the real file
 */
public record SkinFiles(Map<String, Path> resources) {
    /** Where the game finds skins among its resources. */
    public static final String FOLDER = "textures/skin";

    public static String path(String skin) { return FOLDER + "/" + skin + ".png"; }

    public boolean has(String skin) { return resources.containsKey(path(skin)); }

    public static SkinFiles scan(Path folder) {
        Map<String, Path> resources = new HashMap<>();
        if (!Files.isDirectory(folder)) return new SkinFiles(resources);
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't read the skin folder {}", folder, e);
            return new SkinFiles(resources);
        }
        for (Path file : files) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT).replace(' ', '_');
            if (!name.endsWith(".png")) continue;
            String skin = name.substring(0, name.length() - ".png".length());
            if (!skin.matches("[a-z0-9_.-]+")) {
                MobwrightMod.LOGGER.warn("Skipped skin {}: use only letters, numbers, _ and - in its name", file);
            } else if (resources.putIfAbsent(path(skin), file) != null) {
                MobwrightMod.LOGGER.warn("Skipped skin {}: there is another one with the same name", file);
            }
        }
        return new SkinFiles(resources);
    }

    /** False for skins in the very old 64x32 layout, which would look scrambled. */
    public boolean isSquare(String skin) {
        // A PNG starts with 16 bytes of header, then its width and height.
        try (DataInputStream in = new DataInputStream(Files.newInputStream(resources.get(path(skin))))) {
            in.readFully(new byte[16]);
            return in.readInt() == in.readInt();
        } catch (IOException e) {
            return false;
        }
    }
}
