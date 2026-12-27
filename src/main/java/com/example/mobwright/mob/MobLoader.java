package com.example.mobwright.mob;

import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.YamlFolder;
import com.example.mobwright.drop.DropTable;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.link.ItemwrightLink;
import com.example.mobwright.model.ModelFiles;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.npc.NpcDefinition;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.spawner.SpawnerDefinition;
import com.example.mobwright.spawning.SpawnRule;
import com.example.mobwright.work.Buildings;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads everything in config/mobwright: the mobs, the NPCs and so on, and whether they fit together. */
public final class MobLoader {
    /** @param keptOld entries whose new version was broken, so the previous one is still in use */
    public record Result(Map<String, MobDefinition> mobs, Map<String, SpawnerDefinition> spawners,
                         Map<String, NpcDefinition> npcs, Map<String, Faction> factions, Map<String, Skill.Shared> skills,
                         Map<String, DropTable> drops, Map<String, SpawnRule> spawnRules,
                         ModelFiles models, List<Problems.Problem> problems, List<String> keptOld) {
        public static final Result EMPTY = new Result(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of(), ModelFiles.NONE, List.of(), List.of());

        private Result with(List<Problems.Problem> found) {
            return new Result(mobs, spawners, npcs, factions, skills, drops, spawnRules, models, found, keptOld);
        }
    }

    /** @param previous what's in use now */
    public static Result load(Path folder, HolderLookup.Provider registries, Result previous) {
        Problems problems = new Problems();
        ModelFiles models = ModelFiles.scan(folder.resolve("models"));
        List<String> keptOld = new ArrayList<>();

        if (!ItemwrightLink.isAvailable() && hasFiles(folder.resolve("items"))) {
            problems.warn("items", 0, "", "custom items need the Itemwright mod now. With that installed, these files are copied to config/itemwright/items");
        }
        GameLookup lookup = new GameLookup(registries, ItemwrightLink.items(), Buildings.names(folder), models);

        Map<String, DropTable> drops = YamlFolder.load(folder, "drops", "drop table", problems, previous.drops(),
                DropTable::file, keptOld, (id, node) -> DropTable.parse(node, lookup));
        Map<String, Faction> factions = YamlFolder.load(folder, "factions", "faction", problems, previous.factions(),
                Faction::file, keptOld, (id, node) -> Faction.parse(id, node, lookup));
        Map<String, Skill.Shared> skills = YamlFolder.load(folder, "skills", "skill", problems, previous.skills(),
                Skill.Shared::file, keptOld, (id, node) -> Skill.parseShared(id, node, lookup));
        Map<String, MobDefinition> mobs = YamlFolder.load(folder, "mobs", "mob", problems, previous.mobs(),
                MobDefinition::file, keptOld, (id, node) -> MobDefinition.parse(id, node, lookup));
        Map<String, SpawnerDefinition> spawners = YamlFolder.load(folder, "spawners", "spawner", problems, previous.spawners(),
                SpawnerDefinition::file, keptOld, (id, node) -> SpawnerDefinition.parse(id, node, lookup));
        Map<String, SpawnRule> spawnRules = YamlFolder.load(folder, "natural-spawns", "spawn rule", problems, previous.spawnRules(),
                SpawnRule::file, keptOld, (id, node) -> SpawnRule.parse(id, node, lookup));

        SkinFiles skins = SkinFiles.scan(folder.resolve("skins"));
        Map<String, NpcDefinition> npcs = YamlFolder.load(folder, "npcs", "npc", problems, previous.npcs(),
                NpcDefinition::file, keptOld, (id, node) -> NpcDefinition.parse(id, node, lookup, skins));

        Result result = new Result(Map.copyOf(mobs), Map.copyOf(spawners), Map.copyOf(npcs), Map.copyOf(factions), Map.copyOf(skills),
                Map.copyOf(drops), Map.copyOf(spawnRules), models, List.of(), List.copyOf(keptOld));
        checkReferences(lookup, result);
        return result.with(problems.all());
    }

    /** Warns about everything this lookup was asked for that isn't there. */
    public static void checkReferences(GameLookup lookup, Result loaded) {
        for (GameLookup.Reference reference : lookup.mobReferences()) {
            if (loaded.mobs().containsKey(reference.id())) continue;
            ResourceLocation vanilla = ResourceLocation.tryParse(reference.id());
            if (vanilla != null && BuiltInRegistries.ENTITY_TYPE.containsKey(vanilla)) continue;
            reference.node().warn("there is no mob called '" + reference.id() + "'."
                    + GameLookup.closest(reference.id(), BuiltInRegistries.ENTITY_TYPE.keySet(), loaded.mobs().keySet()));
        }
        warnAboutMissing(lookup.skillReferences(), loaded.skills().keySet(), "skill", " in config/mobwright/skills");
        warnAboutMissing(lookup.factionReferences(), loaded.factions().keySet(), "faction", "");
        warnAboutMissing(lookup.dropReferences(), loaded.drops().keySet(), "drop table", " in config/mobwright/drops");
    }

    private static boolean hasFiles(Path folder) {
        String[] files = folder.toFile().list();
        return files != null && files.length > 0;
    }

    private static void warnAboutMissing(List<GameLookup.Reference> references, Set<String> known, String kind, String where) {
        for (GameLookup.Reference reference : references) {
            if (known.contains(reference.id())) continue;
            reference.node().warn("there is no " + kind + " called '" + reference.id() + "'" + where + "." + Suggest.closest(reference.id(), known));
        }
    }

    private MobLoader() {}
}
