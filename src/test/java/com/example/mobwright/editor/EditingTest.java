package com.example.mobwright.editor;

import com.example.mobwright.ModComponents;
import com.example.mobwright.ModItems;
import com.example.mobwright.config.YamlText;
import com.example.mobwright.mob.MobAi;
import com.example.mobwright.mob.MobDraft;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.network.EditorPayloads.Action;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.skill.SkillParts;
import com.example.mobwright.skill.SkillTestAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Making, changing and deleting mobs and NPCs in the game, and the wand. */
@ExtendWith(EphemeralTestServerProvider.class)
class EditingTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    private static final String MOBS = """
            # Keep me
            brute:
              base: zombie
              name: "&6Brute"   # his name
              # tough
              health: 40
              speed: 0.3
              goals: [swim, melee: 1.2, { shoot: { range: 9, every: 2 } }]
              skills:
                - when: hurt    # every time
                  target: self
                  do: [ { heal: 1 } ]
              drops:
                - cake
                - { item: egg, amount: 1-3, chance: 25% }

            # Not me
            imp:
              base: zombie
            """;

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> level.setChunkForced(0, 0, true));
        assertEquals(List.of(), game.load(MOBS).problems());
        game.loadNpcs("tom:\n  name: Tom\n");
        game.ticks(3);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private String file() throws Exception { return Files.readString(folder.resolve("mobs/test.yml")); }

    private MobDraft draft(String id) throws Exception { return new MobDraft(id, YamlText.entry(file(), id)); }

    private List<String> write(MobDraft draft, String id) {
        return game.call(level -> Editing.write(EntryKind.MOB, id, draft.yaml(), level.registryAccess()));
    }

    private ServerPlayer admin() {
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> level.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 2, false)));
        return player;
    }

    @Test
    void theEditorKnowsEveryGoalAndTarget() {
        assertEquals(MobAi.goalNames(), MobDraft.GOAL_HINTS.keySet());
        assertEquals(MobAi.targetNames(), MobDraft.TARGET_HINTS.keySet());
    }

    @Test
    void everythingTheSkillEditorOffersWorks() throws Exception {
        assertEquals(com.example.mobwright.skill.Trigger.ids(com.example.mobwright.skill.Trigger.FOR_MOBS), List.copyOf(SkillParts.WHEN.keySet()));
        assertEquals(com.example.mobwright.skill.Actions.names().stream().sorted().toList(), SkillParts.ACTIONS.keySet().stream().sorted().toList());
        assertEquals(SkillTestAccess.targets(), List.copyOf(SkillParts.TARGETS.keySet()));

        MobDraft draft = draft("imp");
        for (String when : SkillParts.WHEN.keySet()) {
            Map<String, Object> skill = draft.addSkill(when);
            MobDraft.listOf(skill, "do").add(new java.util.LinkedHashMap<>(Map.of("heal", "1", "target", "self")));
        }
        for (String condition : SkillParts.IF.keySet()) {
            Map<String, Object> skill = draft.addSkill("hurt");
            MobDraft.conditionsOf(skill).put(condition, YamlText.readFlow(SkillParts.IF.get(condition).value()));
            MobDraft.listOf(skill, "do").add(Map.of("sound", "entity.cow.ambient"));
        }
        for (String target : SkillParts.TARGETS.keySet()) {
            Map<String, Object> skill = draft.addSkill("hurt");
            skill.put("target", SkillParts.newTarget(target));
            MobDraft.listOf(skill, "do").add(Map.of("sound", "entity.cow.ambient"));
        }
        Map<String, Object> skill = draft.addSkill("attack");
        for (String action : SkillParts.ACTIONS.keySet()) {
            String value = SkillParts.ACTIONS.get(action).value();
            if (List.of("skill", "random-skill", "build", "animation", "cast-spell").contains(action)) continue; // need files of their own
            MobDraft.listOf(skill, "do").add(Map.of(action, YamlText.readFlow(value)));
        }
        assertEquals(List.of(), write(draft, "imp"));
        assertTrue(file().contains("    - when: timer\n      every: 5\n      do:\n"), file());
    }

    @Test
    void theSpellsToChooseFromReachThePlayer() {
        var open = new EditorPayloads.Open(EntryKind.MOB, "imp", "mobs/test.yml", "imp: {}", List.of("bandits"), Map.of("nova", "damage"),
                Map.of("my_bolt", "Forged: My Bolt"), Map.of("fire_mage", "Fire Mage"), Map.of("smith", "Smith"));
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), game.call(level -> level.registryAccess()),
                net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        EditorPayloads.Open.CODEC.encode(buffer, open);
        assertEquals(open, EditorPayloads.Open.CODEC.decode(buffer));
        assertEquals(Map.of(), com.example.mobwright.link.MagicSpellsLink.choices(), "none without that mod");
    }

    @Test
    void valuesInOneLine() {
        for (String text : List.of("5", "30%", "&cRun, {player}!", "Note: this is text", "id: slowness, seconds: 5", "[a, b]",
                "particle: flame, hit: [damage: 4]", "text: '&cPhase two'", "players-within: 6, limit: 1")) {
            Object value = YamlText.readFlow(text);
            assertEquals(value, YamlText.readFlow(YamlText.flow(value)), text);
        }
        assertEquals("&cRun, {player}!", YamlText.readFlow("&cRun, {player}!"));
        assertEquals(Map.of("id", "slowness", "seconds", "5"), YamlText.readFlow("id: slowness, seconds: 5"));
        assertEquals("id: slowness, seconds: 5", YamlText.flow(YamlText.readFlow("id: slowness, seconds: 5")));
        assertThrows(org.yaml.snakeyaml.error.YAMLException.class, () -> YamlText.readFlow("id: [slowness"));
        for (SkillParts.Part part : List.of(SkillParts.ACTIONS, SkillParts.IF, SkillParts.TARGETS).stream().flatMap(map -> map.values().stream()).toList()) {
            if (!part.value().isEmpty()) YamlText.readFlow(part.value());
        }
    }

    @Test
    void savingWithoutChangesLeavesTheFileAlone() throws Exception {
        assertEquals(List.of(), write(draft("brute"), "brute"));
        assertEquals(MOBS, file());
        // Also for every example.
        String examples;
        try (InputStream in = Mobs.class.getResourceAsStream("/examples/mobs/examples.yml")) {
            examples = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        for (String id : YamlText.read(examples).keySet()) {
            MobDraft draft = new MobDraft(id, YamlText.entry(examples, id));
            assertEquals(YamlText.read(examples).get(id), YamlText.read(draft.yaml()).get(id));
            assertEquals(examples, YamlText.replaceEntry(examples, id, draft.yaml()));
            draft.drops().forEach(drop -> MobDraft.dropText(drop, "item"));
            draft.skills().forEach(com.example.mobwright.skill.SkillParts::describe);
        }
    }

    @Test
    void changesOnlyWhatWasChanged() throws Exception {
        MobDraft draft = draft("brute");
        draft.setText("health", "50");
        draft.setText("speed", "");
        draft.setText("damage", "7");
        draft.setGear("hand", "stone_axe");
        draft.setBossBar(true);
        draft.setBarText("color", "blue");
        List<Object> goals = draft.behaviour("goals");
        assertEquals(List.of("swim", "melee", "shoot"), goals.stream().map(MobDraft::nameOf).toList());
        assertEquals("1.2", MobDraft.optionOf(goals.get(1)));
        assertNull(MobDraft.optionOf(goals.get(2)), "has more than one option");
        MobDraft.setOption(goals, 1, "");
        goals.add("look-around");
        draft.startBehaviour("targets");
        draft.behaviour("targets").add("mobs");
        MobDraft.setOption(draft.behaviour("targets"), 1, "pig, cow");
        draft.setDropText(0, "chance", "10%");
        draft.setDropText(1, "amount", "");
        draft.addDrop();
        assertEquals(List.of("hurt: heal"), draft.skills().stream().map(com.example.mobwright.skill.SkillParts::describe).toList());

        assertEquals(List.of(), write(draft, "brute"));
        String text = file();
        assertTrue(text.startsWith("# Keep me\nbrute:\n  base: zombie\n  name: \"&6Brute\"   # his name\n"), text);
        assertTrue(text.contains("  health: 50\n  damage: 7\n"), text);
        assertTrue(text.contains("  skills:\n    - when: hurt    # every time\n      target: self\n      do: [ { heal: 1 } ]\n"), text);
        assertTrue(text.endsWith("\n# Not me\nimp:\n  base: zombie\n"), text);
        assertFalse(text.contains("speed"), text);
        assertEquals(YamlText.read(draft.yaml()).get("brute"), YamlText.read(text).get("brute"));
    }

    @Test
    void mobsInTheWorldChangeToo() throws Exception {
        ServerPlayer player = admin();
        Mob brute = game.call(level -> Mobs.spawn(level, Mobs.definitions().get("brute"), SPOT, 0));
        game.run(level -> brute.setHealth(20));
        MobDraft draft = draft("brute");
        draft.setText("health", "60");
        draft.setText("speed", "");
        draft.setText("name", "Boss");
        draft.setGear("hand", "stone_axe");
        game.run(level -> {
            Editing.save(player, EntryKind.MOB, "brute", draft.yaml());
            assertEquals(60, brute.getMaxHealth());
            assertEquals(30, brute.getHealth(), 0.01, "still half");
            assertEquals(0.23, brute.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED), 0.001, "like a zombie again");
            assertEquals("Boss", brute.getName().getString());
            assertTrue(brute.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.STONE_AXE));
        });
    }

    @Test
    void mistakesAreNotSaved() throws Exception {
        MobDraft draft = draft("brute");
        draft.setText("base", "zombi");
        assertTrue(write(draft, "brute").toString().contains("zombie"));
        assertEquals(MOBS, file());
        game.run(level -> assertFalse(Editing.create(EntryKind.MOB, "../evil", "zombie", level.registryAccess()).isEmpty()));
    }

    @Test
    void createsCopiesAndDeletes() throws Exception {
        game.run(level -> {
            assertEquals(List.of(), Editing.create(EntryKind.MOB, "sand_worm", "silverfish", level.registryAccess()));
            assertEquals(List.of(), Editing.copy(EntryKind.MOB, "brute", "brute_2", level.registryAccess()));
            assertFalse(Editing.copy(EntryKind.MOB, "brute", "imp", level.registryAccess()).isEmpty(), "that one exists");
            assertFalse(Editing.copy(EntryKind.MOB, "nobody", "new", level.registryAccess()).isEmpty());
            Mobs.reload(level.getServer());
            assertEquals("Sand worm", Mobs.definitions().get("sand_worm").name().getString());
            assertSame(EntityType.SILVERFISH, Mobs.definitions().get("sand_worm").base());
            assertEquals(1, Mobs.definitions().get("brute_2").skills().size());

            assertEquals(List.of(), Editing.delete(EntryKind.MOB, "brute"));
            assertEquals(List.of(), Editing.delete(EntryKind.MOB, "sand_worm"));
            Mobs.reload(level.getServer());
            assertEquals(java.util.Set.of("imp", "brute_2"), Mobs.definitions().keySet());
        });
        assertEquals("# Keep me\n\n# Not me\nimp:\n  base: zombie\n", file());
        assertFalse(Files.exists(folder.resolve("mobs/sand_worm.yml")), "nothing left in it");
        String kept = Files.readString(folder.resolve("deleted/mobs-brute.yml"));
        assertTrue(kept.startsWith("brute:\n") && kept.contains("# tough") && kept.endsWith("chance: 25% }\n"), kept);
    }

    @Test
    void onlyAdminsCanUseTheManager() throws Exception {
        ServerPlayer player = game.addPlayer(SPOT);
        Mob brute = game.call(level -> Mobs.spawn(level, Mobs.definitions().get("brute"), SPOT, 0));
        game.run(level -> {
            for (Action action : Action.values()) Manager.act(player, new EditorPayloads.Act(action, EntryKind.MOB, action == Action.CREATE ? "new" : "brute", "zombie"));
            player.setShiftKeyDown(true);
            WandItem.useOnMob(player, brute);
            assertFalse(brute.isRemoved());
            Mobs.reload(level.getServer());
            assertEquals(2, Mobs.definitions().size());
            assertTrue(player.getInventory().isEmpty());
        });
        assertEquals(MOBS, file());
    }

    @Test
    void theWandPlacesAndRemoves() {
        ServerPlayer player = admin();
        game.run(level -> {
            Manager.act(player, new EditorPayloads.Act(Action.PICK, EntryKind.NPC, "tom", ""));
            ItemStack wand = player.getInventory().getItem(0);
            assertTrue(wand.is(ModItems.WAND.get()), "gets a wand if there was none");
            assertEquals(new Picked(EntryKind.NPC, "tom"), wand.get(ModComponents.PICKED.get()));
            Manager.act(player, new EditorPayloads.Act(Action.PICK, EntryKind.MOB, "imp", ""));
            assertEquals("imp", wand.get(ModComponents.PICKED.get()).id(), "no second wand");

            assertEquals("", Manager.place(level, EntryKind.NPC, "tom", SPOT, 0));
            assertFalse(Manager.place(level, EntryKind.NPC, "nobody", SPOT, 0).isEmpty());
            assertEquals("", Manager.place(level, EntryKind.MOB, "imp", SPOT, 0));
            assertEquals(3, Manager.entries().size(), "brute, imp and tom");
        });
        game.ticks(2);
        game.run(level -> {
            NpcEntity tom = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(5)).getFirst();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WAND.get()));
            WandItem.useOnMob(player, tom);
            assertFalse(tom.isRemoved());
            player.setShiftKeyDown(true);
            WandItem.useOnMob(player, tom);
            assertTrue(tom.isRemoved());
            Mob cow = EntityType.COW.create(level);
            WandItem.useOnMob(player, cow);
            assertFalse(cow.isRemoved(), "never removes ordinary mobs");
        });
    }
}
