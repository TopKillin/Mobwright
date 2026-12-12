package com.example.mobwright.config;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

/** Reads every .yml file in one folder, where each file holds entries that start with their id. */
public final class YamlFolder {
    @FunctionalInterface
    public interface Parser<T> {
        /** Problems are noted on the node. If there were any errors, the result isn't used. */
        @Nullable
        T parse(String id, ConfigNode node);
    }

    /**
     * @param root     config/mobwright
     * @param folder   the folder inside it, like "mobs"
     * @param kind     what one entry is called in messages, like "mob"
     * @param previous the entries in use now. If an entry has a mistake in it, its previous version is kept,
     *                 so a typo doesn't make it vanish from a running world
     * @param fileOf   tells which file an entry came from
     * @param keptOld  receives the ids whose previous version is still in use
     */
    public static <T> Map<String, T> load(Path root, String folder, String kind, Problems problems,
                                          Map<String, T> previous, Function<T, String> fileOf,
                                          List<String> keptOld, Parser<T> parser) {
        Map<String, T> entries = new TreeMap<>();
        Map<String, String> seenIn = new HashMap<>();
        for (Path path : files(root.resolve(folder), problems)) {
            String file = root.relativize(path).toString().replace('\\', '/');
            ConfigNode content = read(path, file, kind, problems);
            if (content == null) {
                previous.forEach((id, old) -> {
                    if (fileOf.apply(old).equals(file) && entries.putIfAbsent(id, old) == null) keptOld.add(id);
                });
                continue;
            }
            for (String id : content.keys()) {
                ConfigNode node = content.get(id);
                if (!id.matches("[a-z0-9_-]+")) {
                    node.error(kind + " ids can only use small letters, numbers, _ and -");
                    continue;
                }
                String otherFile = seenIn.putIfAbsent(id, file);
                if (otherFile != null) {
                    node.error("there is already a " + kind + " called '" + id + "' in " + otherFile);
                    continue;
                }
                long errorsBefore = problems.errorCount();
                T entry = parser.parse(id, node);
                if (entry != null && problems.errorCount() == errorsBefore) {
                    entries.put(id, entry);
                } else if (previous.containsKey(id)) {
                    entries.put(id, previous.get(id));
                    keptOld.add(id);
                }
            }
        }
        return entries;
    }

    private static List<Path> files(Path folder, Problems problems) {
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

    @Nullable
    private static ConfigNode read(Path path, String file, String kind, Problems problems) {
        try {
            String text = Files.readString(path);
            // Notepad sometimes puts an invisible marker at the start of the file.
            return ConfigNode.parseFile(file, text.startsWith("﻿") ? text.substring(1) : text, kind, problems);
        } catch (CharacterCodingException e) {
            problems.error(file, 0, "", "save this file as UTF-8 (in Notepad: File > Save as > Encoding)");
        } catch (IOException e) {
            problems.error(file, 0, "", "can't read this file: " + e.getMessage());
        }
        return null;
    }

    private YamlFolder() {}
}
