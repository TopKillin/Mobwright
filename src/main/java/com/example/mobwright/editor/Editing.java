package com.example.mobwright.editor;

import com.example.mobwright.link.ItemwrightLink;
import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.YamlText;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.link.MagicSpellsLink;
import com.example.mobwright.link.RolesLink;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.Dialog;
import com.example.mobwright.skill.SkillParts;
import com.example.mobwright.work.Buildings;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.TreeMap;
import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The server's side of the editors: sends one mob or NPC to the player, checks what comes back and changes the files. */
public final class Editing {
    /** Far more than any dialog needs, but keeps someone from filling the disk. */
    public static final int MAX_LENGTH = 200_000;

    /** The same people who may use /mobwright. */
    public static boolean mayEdit(ServerPlayer player) { return player.hasPermissions(2); }

    /** Shows the editor, or tells the player in chat why not. */
    public static void open(ServerPlayer player, EntryKind kind, String id) {
        if (!mayEdit(player)) return;
        RolesLink.Source roles = RolesLink.source;
        try {
            PacketDistributor.sendToPlayer(player, new EditorPayloads.Open(kind, id, kind.fileOf(id) == null ? "" : kind.fileOf(id),
                    YamlText.write(Map.of(id, read(kind, id))), Mobs.factions().keySet().stream().sorted().toList(), sharedSkills(), MagicSpellsLink.choices(),
                    roles == null ? Map.of() : roles.classes(), roles == null ? Map.of() : roles.jobs()));
        } catch (IOException | YAMLException e) {
            player.sendSystemMessage(Component.literal("Can't edit this " + kind.label() + ": " + e.getMessage()));
        }
    }

    public static void sendSpells(ServerPlayer player) {
        if (mayEdit(player)) PacketDistributor.sendToPlayer(player, new EditorPayloads.Spells(MagicSpellsLink.choices()));
    }

    /** The skills in the skills folder, and what each does. */
    private static Map<String, String> sharedSkills() {
        Map<String, String> skills = new LinkedHashMap<>();
        Map<String, Map<String, Object>> files = new HashMap<>();
        for (String id : new TreeMap<>(Mobs.skills()).keySet()) {
            Map<String, Object> file = files.computeIfAbsent(Mobs.skills().get(id).file(), name -> {
                try {
                    return YamlText.read(Files.readString(Mobs.folder().resolve(name)));
                } catch (IOException | YAMLException e) {
                    return Map.of();
                }
            });
            skills.put(id, SkillParts.describe(file.get(id)));
        }
        return skills;
    }

    /** What its file says now. */
    private static Object read(EntryKind kind, String id) throws IOException, YAMLException {
        String file = kind.fileOf(id);
        if (file == null) throw new YAMLException("there is no " + kind.label() + " called '" + id + "' in your files");
        Object entry = YamlText.read(Files.readString(Mobs.folder().resolve(file))).get(id);
        if (!(entry instanceof Map)) throw new YAMLException("'" + id + "' isn't in " + file + " any more. Type /mobwright reload");
        return entry;
    }

    /** The player pressed Save. */
    public static void save(ServerPlayer player, EntryKind kind, String id, String yaml) {
        MobDefinition before = kind == EntryKind.MOB ? Mobs.definitions().get(id) : null;
        List<String> problems = mayEdit(player) ? write(kind, id, yaml, player.registryAccess()) : List.of("You're not allowed to edit this");
        boolean saved = problems.isEmpty();
        if (saved) {
            Mobs.reload(player.server);
            if (kind == EntryKind.MOB) Mobs.updateStats(player.server, id, before);
            // Not wrong enough to refuse it, but good to know. Like a faction that doesn't exist.
            String file = kind.fileOf(id);
            problems = Mobs.lastLoad().problems().stream()
                    .filter(problem -> problem.file().equals(file) && (problem.where() + " ").startsWith(id + " "))
                    .map(problem -> describe(id, problem)).toList();
            MobwrightMod.LOGGER.info("{} changed the {} {}", player.getGameProfile().getName(), kind.label(), id);
        }
        PacketDistributor.sendToPlayer(player, new EditorPayloads.SaveResult(kind, id, saved, problems));
    }

    /**
     * Makes a file for a new one. Returns what went wrong, or an empty list.
     *
     * @param base for a mob: which normal mob it behaves like
     */
    public static List<String> create(EntryKind kind, String id, String base, HolderLookup.Provider registries) {
        List<String> problems = checkNewId(kind, id);
        if (!problems.isEmpty()) return problems;
        Map<String, Object> entry = new LinkedHashMap<>();
        if (kind == EntryKind.MOB) entry.put("base", base);
        String name = id.replace('_', ' ').strip();
        entry.put("name", name.isEmpty() ? id : Character.toUpperCase(name.charAt(0)) + name.substring(1));
        if (kind == EntryKind.NPC) entry.put("dialog", Map.of(Dialog.START, Map.of("text", "Hello, {player}!")));
        return write(kind, id, YamlText.write(Map.of(id, entry)), registries);
    }

    /** Puts a copy in a file of its own. Returns what went wrong, or an empty list. */
    public static List<String> copy(EntryKind kind, String id, String newId, HolderLookup.Provider registries) {
        List<String> problems = checkNewId(kind, newId);
        if (!problems.isEmpty()) return problems;
        try {
            return write(kind, newId, YamlText.write(Map.of(newId, read(kind, id))), registries);
        } catch (IOException | YAMLException e) {
            return List.of("Can't copy it: " + e.getMessage());
        }
    }

    private static List<String> checkNewId(EntryKind kind, String id) {
        if (!id.matches("[a-z0-9_-]+")) return List.of("ids can only use small letters, numbers, _ and -");
        if (kind.ids().contains(id)) return List.of("There already is a" + (kind == EntryKind.NPC ? "n NPC" : " mob") + " called '" + id + "'");
        if (Files.exists(newFile(kind, id))) return List.of(kind.folder() + "/" + id + ".yml already exists. Fix or delete that file first");
        return List.of();
    }

    private static Path newFile(EntryKind kind, String id) { return Mobs.folder().resolve(kind.folder()).resolve(id + ".yml"); }

    /**
     * Takes it out of its file. The text goes to config/mobwright/deleted, so it can be brought back by hand.
     * Returns what went wrong, or an empty list.
     */
    public static List<String> delete(EntryKind kind, String id) {
        String name = kind.fileOf(id);
        if (name == null) return List.of("There is no " + kind.label() + " called '" + id + "'");
        Path folder = Mobs.folder();
        Path file = folder.resolve(name);
        try {
            String before = Files.readString(file);
            String removed = YamlText.entry(before, id);
            if (removed == null) return List.of("'" + id + "' isn't in " + name + " any more. Type /mobwright reload");
            String after = YamlText.replaceEntry(before, id, null);
            checkOthersAreTheSame(before, after, id, null);

            Path bin = folder.resolve("deleted");
            Files.createDirectories(bin);
            Path kept = bin.resolve(kind.folder() + "-" + id + ".yml");
            for (int number = 2; Files.exists(kept); number++) kept = bin.resolve(kind.folder() + "-" + id + "-" + number + ".yml");
            Files.writeString(kept, removed);

            if (after.isBlank()) Files.delete(file);
            else replaceFile(file, after);
            return List.of();
        } catch (YAMLException e) {
            return List.of("Can't change " + name + ": there's a mistake in the file. Nothing was changed. Type /mobwright reload to see it");
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't delete {} from {}", id, file, e);
            return List.of("Can't write the file: " + e.getMessage());
        }
    }

    /**
     * Puts one into its file, but only if there are no mistakes in it. Returns the mistakes.
     *
     * @param yaml "id:" with its options under it. It comes from a player's game, so nothing about it is trusted
     */
    public static List<String> write(EntryKind kind, String id, String yaml, HolderLookup.Provider registries) {
        if (!id.matches("[a-z0-9_-]+")) return List.of("ids can only use small letters, numbers, _ and -");
        if (yaml.length() > MAX_LENGTH) return List.of("This " + kind.label() + " is too big");
        Path folder = Mobs.folder();
        String old = kind.fileOf(id);
        Path file = old == null ? newFile(kind, id) : folder.resolve(old);
        try {
            Map<String, Object> content = YamlText.read(yaml);
            if (!content.keySet().equals(Set.of(id))) return List.of("The editor sent something strange. Nothing was saved");
            // Written again here, so the file always has the same tidy layout.
            String entry = YamlText.write(content);

            Problems problems = new Problems();
            ConfigNode node = ConfigNode.parseFile("", entry, kind.label(), problems);
            if (node != null && node.get(id) != null) {
                kind.check(id, node.get(id), new GameLookup(registries, ItemwrightLink.items(), Buildings.names(folder), Mobs.models()), folder);
            }
            if (problems.errorCount() > 0) {
                return problems.all().stream().filter(Problems.Problem::blocking).map(problem -> describe(id, problem)).toList();
            }

            String before = Files.exists(file) ? Files.readString(file) : "";
            String after = YamlText.replaceEntry(before, id, entry);
            checkOthersAreTheSame(before, after, id, content.get(id));
            Files.createDirectories(file.getParent());
            replaceFile(file, after);
            return List.of();
        } catch (YAMLException e) {
            return List.of("Can't save to " + folder.relativize(file).toString().replace('\\', '/') + ": there's a mistake in the file. "
                    + "Nothing was changed. Type /mobwright reload to see it");
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't save {}", file, e);
            return List.of("Can't write the file: " + e.getMessage());
        }
    }

    /** Via a second file, so a crash in the middle can't leave half a file behind. */
    private static void replaceFile(Path file, String text) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, text);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** @param entry null if it should be gone */
    private static void checkOthersAreTheSame(String before, String after, String id, @Nullable Object entry) {
        Map<String, Object> expected = YamlText.read(before);
        if (entry == null) expected.remove(id);
        else expected.put(id, entry);
        if (!expected.equals(YamlText.read(after))) throw new YAMLException("the file has an unusual layout");
    }

    /** Without the line number, which means nothing to someone looking at the editor. */
    private static String describe(String id, Problems.Problem problem) {
        String where = problem.where().startsWith(id + " > ") ? problem.where().substring(id.length() + 3) : "";
        return (where.isEmpty() ? "" : where + ": ") + problem.message();
    }

    private Editing() {}
}
