package com.example.mobwright.mob;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.YamlFolder;
import com.example.mobwright.drop.DropTable;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.item.ItemDefinition;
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
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads everything in config/mobwright: the mobs, the items, the NPCs and so on, and whether they fit together. */
public final class MobLoader {
    /** @param keptOld entries whose new version was broken, so the previous one is still in use */
    public record Result(Map<String, MobDefinition> mobs, Map<String, SpawnerDefinition> spawners,
                         Map<String, NpcDefinition> npcs, Map<String, Faction> factions, Map<String, Skill.Shared> skills,
                         Map<String, ItemDefinition> items, Map<String, DropTable> drops, Map<String, SpawnRule> spawnRules,
                         List<Problems.Problem> problems, List<String> keptOld) {
        public static final Result EMPTY = new Result(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of(), Map.of(), List.of(), List.of());
    }

    /** @param previous what's in use now */
    public static Result load(Path folder, HolderLookup.Provider registries, Result previous) {
        Problems problems = new Problems();
        ModelFiles models = ModelFiles.scan(folder.resolve("models"));
        List<String> keptOld = new ArrayList<>();

        // Items first, since everything else can use them. Their skills can use other items as well, so we read them twice.
        // The first time is only to know which ones there are. What's wrong with them is reported the second time.
        Map<String, ItemStack> stacks = new HashMap<>();
        GameLookup firstLook = new GameLookup(registries, Map.of(), List.of());
        YamlFolder.load(folder, "items", "item", new Problems(), previous.items(), ItemDefinition::file, new ArrayList<>(),
                (id, node) -> ItemDefinition.parse(id, node, firstLook, false)).forEach((id, item) -> stacks.put(id, item.stack()));
        GameLookup lookup = new GameLookup(registries, stacks, Buildings.names(folder));
        Map<String, ItemDefinition> items = YamlFolder.load(folder, "items", "item", problems, previous.items(),
                ItemDefinition::file, keptOld, (id, node) -> ItemDefinition.parse(id, node, lookup, true));
        stacks.clear();
        items.forEach((id, item) -> stacks.put(id, item.stack()));

        Map<String, DropTable> drops = YamlFolder.load(folder, "drops", "drop table", problems, previous.drops(),
                DropTable::file, keptOld, (id, node) -> DropTable.parse(node, lookup));
        Map<String, Faction> factions = YamlFolder.load(folder, "factions", "faction", problems, previous.factions(),
                Faction::file, keptOld, (id, node) -> Faction.parse(id, node, lookup));
        Map<String, Skill.Shared> skills = YamlFolder.load(folder, "skills", "skill", problems, previous.skills(),
                Skill.Shared::file, keptOld, (id, node) -> Skill.parseShared(id, node, lookup));
        Map<String, MobDefinition> mobs = YamlFolder.load(folder, "mobs", "mob", problems, previous.mobs(),
                MobDefinition::file, keptOld, (id, node) -> {
                    MobDefinition mob = MobDefinition.parse(id, node, lookup);
                    if (mob != null && mob.model() != null) checkModel(node.get("model"), mob.model(), models);
                    return mob;
                });
        Map<String, SpawnerDefinition> spawners = YamlFolder.load(folder, "spawners", "spawner", problems, previous.spawners(),
                SpawnerDefinition::file, keptOld, (id, node) -> SpawnerDefinition.parse(id, node, lookup));
        Map<String, SpawnRule> spawnRules = YamlFolder.load(folder, "natural-spawns", "spawn rule", problems, previous.spawnRules(),
                SpawnRule::file, keptOld, (id, node) -> SpawnRule.parse(id, node, lookup));

        SkinFiles skins = SkinFiles.scan(folder.resolve("skins"));
        Map<String, NpcDefinition> npcs = YamlFolder.load(folder, "npcs", "npc", problems, previous.npcs(),
                NpcDefinition::file, keptOld, (id, node) -> {
                    NpcDefinition npc = NpcDefinition.parse(id, node, lookup, skins);
                    if (npc != null && npc.model() != null) checkModel(node.get("model"), npc.model(), models);
                    return npc;
                });

        for (GameLookup.Reference reference : lookup.mobReferences()) {
            if (mobs.containsKey(reference.id())) continue;
            ResourceLocation vanilla = ResourceLocation.tryParse(reference.id());
            if (vanilla != null && BuiltInRegistries.ENTITY_TYPE.containsKey(vanilla)) continue;
            reference.node().warn("there is no mob called '" + reference.id() + "'." + Suggest.closest(reference.id(), mobs.keySet()));
        }
        warnAboutMissing(lookup.skillReferences(), skills.keySet(), "skill", " in config/mobwright/skills");
        warnAboutMissing(lookup.factionReferences(), factions.keySet(), "faction", "");
        warnAboutMissing(lookup.dropReferences(), drops.keySet(), "drop table", " in config/mobwright/drops");
        return new Result(Map.copyOf(mobs), Map.copyOf(spawners), Map.copyOf(npcs), Map.copyOf(factions), Map.copyOf(skills),
                Map.copyOf(items), Map.copyOf(drops), Map.copyOf(spawnRules), problems.all(), List.copyOf(keptOld));
    }

    private static void warnAboutMissing(List<GameLookup.Reference> references, Set<String> known, String kind, String where) {
        for (GameLookup.Reference reference : references) {
            if (known.contains(reference.id())) continue;
            reference.node().warn("there is no " + kind + " called '" + reference.id() + "'" + where + "." + Suggest.closest(reference.id(), known));
        }
    }

    private static void checkModel(ConfigNode node, String model, ModelFiles models) {
        if (models.hasModel(model)) return;
        node.warn(models.hasUnexported(model)
                ? model + ".bbmodel is a Blockbench project. Export it first: File > Export > Export Bedrock Geometry"
                : "there is no " + model + ".geo.json in config/mobwright/models, so the model won't show");
    }

    private MobLoader() {}
}
