package com.example.mobwright.npc;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.YamlText;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.work.Buildings;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yaml.snakeyaml.error.YAMLException;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The server's side of the NPC editor: sends an NPC's part of the file to the player, checks what comes back and saves it. */
public final class NpcEditing {
    /** Far more than any dialog needs, but keeps someone from filling the disk. */
    static final int MAX_LENGTH = 200_000;

    /** The same people who may use /mobwright. */
    public static boolean mayEdit(ServerPlayer player) { return player.hasPermissions(2); }

    /** Shows the editor, or tells the player in chat why not. */
    public static void open(ServerPlayer player, String id) {
        if (!mayEdit(player)) return;
        NpcDefinition npc = Mobs.npcs().get(id);
        try {
            if (npc == null) throw new YAMLException("there is no NPC called '" + id + "' in your files");
            Object entry = YamlText.read(Files.readString(Mobs.folder().resolve(npc.file()))).get(id);
            if (!(entry instanceof Map)) throw new YAMLException("'" + id + "' isn't in " + npc.file() + " any more. Type /mobwright reload");
            PacketDistributor.sendToPlayer(player, new EditorPayloads.Open(id, YamlText.write(Map.of(id, entry)),
                    Mobs.factions().keySet().stream().sorted().toList()));
        } catch (IOException | YAMLException e) {
            player.sendSystemMessage(Component.literal("Can't edit this NPC: " + e.getMessage()));
        }
    }

    /** The player pressed Save. */
    public static void save(ServerPlayer player, String id, String yaml) {
        List<String> problems = mayEdit(player) ? write(id, yaml, player.registryAccess()) : List.of("You're not allowed to edit NPCs");
        if (problems.isEmpty()) {
            Mobs.reload(player.server);
            MobwrightMod.LOGGER.info("{} changed the NPC {}", player.getGameProfile().getName(), id);
        }
        PacketDistributor.sendToPlayer(player, new EditorPayloads.SaveResult(id, problems));
    }

    /** The editor wants to show what a mob looks like. */
    public static void sendLook(ServerPlayer player, String mob) {
        EntityType<?> type = mayEdit(player) ? EntityType.byString(mob).orElse(null) : null;
        if (type == null || !Disguise.isPossible(type)) return;
        PacketDistributor.sendToPlayer(player, new EditorPayloads.Look(mob, Disguise.create(player.serverLevel(), type, player.position())));
    }

    /** Makes a file for a new NPC. Returns what went wrong, or an empty list. */
    public static List<String> create(String id, HolderLookup.Provider registries) {
        if (Mobs.npcs().containsKey(id)) return List.of("There already is an NPC called '" + id + "'");
        if (Files.exists(newFile(id))) return List.of("npcs/" + id + ".yml already exists. Fix or delete that file first");
        Map<String, Object> npc = new LinkedHashMap<>();
        String name = id.replace('_', ' ').strip();
        npc.put("name", name.isEmpty() ? id : Character.toUpperCase(name.charAt(0)) + name.substring(1));
        npc.put("dialog", Map.of(Dialog.START, Map.of("text", "Hello, {player}!")));
        return write(id, YamlText.write(Map.of(id, npc)), registries);
    }

    private static Path newFile(String id) { return Mobs.folder().resolve("npcs").resolve(id + ".yml"); }

    /**
     * Puts an NPC into its file, but only if there are no mistakes in it. Returns the mistakes.
     *
     * @param yaml "id:" with its options under it. It comes from a player's game, so nothing about it is trusted
     */
    static List<String> write(String id, String yaml, HolderLookup.Provider registries) {
        if (!id.matches("[a-z0-9_-]+")) return List.of("NPC ids can only use small letters, numbers, _ and -");
        if (yaml.length() > MAX_LENGTH) return List.of("This NPC is too big");
        Path folder = Mobs.folder();
        NpcDefinition old = Mobs.npcs().get(id);
        Path file = old == null ? newFile(id) : folder.resolve(old.file());
        try {
            Map<String, Object> content = YamlText.read(yaml);
            if (!content.keySet().equals(Set.of(id))) return List.of("The editor sent something strange. Nothing was saved");
            // Written again here, so the file always has the same tidy layout.
            String entry = YamlText.write(content);

            Problems problems = new Problems();
            ConfigNode node = ConfigNode.parseFile("", entry, "npc", problems);
            if (node != null && node.get(id) != null) {
                Map<String, ItemStack> items = new HashMap<>();
                Mobs.items().forEach((itemId, item) -> items.put(itemId, item.stack()));
                NpcDefinition.parse(id, node.get(id), new GameLookup(registries, items, Buildings.names(folder), Mobs.models()), SkinFiles.scan(folder.resolve("skins")));
            }
            if (problems.errorCount() > 0) {
                return problems.all().stream().filter(Problems.Problem::blocking).map(problem -> describe(id, problem)).toList();
            }

            String before = Files.exists(file) ? Files.readString(file) : "";
            String after = YamlText.replaceEntry(before, id, entry);
            checkOthersAreTheSame(before, after, id, content.get(id));
            Files.createDirectories(file.getParent());
            // Via a second file, so a crash in the middle can't leave half an NPC behind.
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, after);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            return List.of();
        } catch (YAMLException e) {
            return List.of("Can't save to " + folder.relativize(file).toString().replace('\\', '/') + ": there's a mistake in the file. "
                    + "Nothing was changed. Type /mobwright reload to see it");
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Can't save {}", file, e);
            return List.of("Can't write the file: " + e.getMessage());
        }
    }

    private static void checkOthersAreTheSame(String before, String after, String id, @Nullable Object entry) {
        Map<String, Object> expected = YamlText.read(before);
        expected.put(id, entry);
        if (!expected.equals(YamlText.read(after))) throw new YAMLException("the file has an unusual layout");
    }

    /** Without the line number, which means nothing to someone looking at the editor. */
    private static String describe(String id, Problems.Problem problem) {
        String where = problem.where().startsWith(id + " > ") ? problem.where().substring(id.length() + 3) : "";
        return (where.isEmpty() ? "" : where + ": ") + problem.message();
    }

    private NpcEditing() {}
}
