package com.example.mobwright.npc;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.link.RolesLink;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Answers, trades, helpers, drops and skills for some classes and jobs only. A pretend Spellwright says what the player is. */
@ExtendWith(EphemeralTestServerProvider.class)
class NeedsTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    private static final String NPCS = """
            master:
              dialog:
                start:
                  text: Hello
                  answers:
                    - { text: Fire, needs: { class: [ mage, priest ] } }
                    - { text: Nobody yet, needs: { not: { class: any } } }
                    - { text: Smiths, needs: { job-level: { smith: 10 }, magic-level: 3 } }
                    - { text: Bye }
            shop:
              role:
                type: trader
                needs: { class: any }
                trades:
                  - { item: bread, price: 1 emerald }
                  - { item: anvil, price: 1 emerald, needs: { job-level: { smith: 5 } } }
            helper:
              role: { type: follower, needs: { class: mage } }
            """;

    private static final class Pretend implements RolesLink.Source {
        String role = "";
        int smith = 1, magic = 1;

        @Override public boolean hasClasses() { return true; }
        @Override public boolean hasJobs() { return true; }
        @Override public boolean hasLevels() { return true; }
        @Override public boolean isClass(ServerPlayer player, String id) { return id.equals("any") ? !role.isEmpty() : role.equals(id); }
        @Override public int jobLevel(ServerPlayer player, String job) { return smith; }
        @Override public int magicLevel(ServerPlayer player) { return magic; }
        @Override public Map<String, String> classes() { return Map.of("mage", "Fire Mage", "priest", "Priest"); }
        @Override public Map<String, String> jobs() { return Map.of("smith", "Smith"); }
    }

    @TempDir
    Path folder;
    private TestServer game;
    private ServerPlayer player;
    private final Pretend roles = new Pretend();

    @BeforeEach
    void setUp(MinecraftServer server) {
        RolesLink.source = roles;
        game = new TestServer(server, folder);
        game.run(level -> level.setChunkForced(0, 0, true));
        player = game.addPlayer(SPOT.add(2, 0, 0));
    }

    @AfterEach
    void cleanUp() {
        RolesLink.source = null;
        game.cleanUp();
    }

    private NpcEntity place(String id) {
        NpcEntity npc = game.call(level -> NpcEntity.place(level, Mobs.npcs().get(id), SPOT, 90));
        game.ticks(2);
        return npc;
    }

    private List<String> answers(NpcEntity npc) {
        return game.call(level -> {
            npc.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            List<String> answers = Conversations.choices(player);
            if (Conversations.current(player) != null) Conversations.answer(player, Conversations.current(player).getKey(), -1);
            return answers;
        });
    }

    @Test
    void npcsLookAtYourClassAndJobs() throws Exception {
        assertEquals(List.of(), game.loadNpcs(NPCS).problems());
        NpcEntity master = place("master");
        assertEquals(List.of("Nobody yet", "Bye"), answers(master));
        roles.role = "priest";
        roles.smith = 10;
        assertEquals(List.of("Fire", "Bye"), answers(master), "and the magic level counts too");
        roles.magic = 3;
        assertEquals(List.of("Fire", "Smiths", "Bye"), answers(master));

        NpcEntity helper = place("helper");
        assertEquals(List.of(), answers(helper));
        roles.role = "mage";
        assertEquals(List.of("Come with me", "Goodbye"), answers(helper));
        game.run(level -> helper.hire(player, (Role.Follower) helper.role()));
        roles.role = "";
        assertEquals(List.of("Wait here", "You can go home now", "Goodbye"), answers(helper), "someone who hired it can always send it home");

        NpcEntity shop = place("shop");
        game.run(level -> assertEquals(2, new Shop(shop, (Role.Trader) shop.role(), player).getOffers().size()));
        roles.smith = 4;
        game.run(level -> assertEquals(1, new Shop(shop, (Role.Trader) shop.role(), player).getOffers().size()));
    }

    /** What falls when this player kills it. */
    private List<String> drops() {
        game.run(level -> {
            Mob mob = Mobs.spawnAny(level, "imp", SPOT, 0);
            mob.hurt(level.damageSources().playerAttack(player), 1000);
        });
        game.ticks(2);
        return game.call(level -> {
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(20));
            List<String> names = new TreeSet<>(items.stream().map(ItemEntity::getItem).map(ItemStack::getItem).map(Object::toString).toList()).stream().toList();
            items.forEach(ItemEntity::discard);
            return names;
        });
    }

    @Test
    void dropsAndSkillsToo() throws Exception {
        assertEquals(List.of(), game.load("""
                imp:
                  base: zombie
                  drops:
                    - { item: blaze_rod, if: { class: mage } }
                    - { item: bone, if: { not: { class: mage } } }
                    - { item: iron_ingot, if: { job-level: { smith: 10 } } }
                  skills:
                    - { when: hurt, if: { class: any }, target: attacker, do: [ effect: { id: glowing, seconds: 60 } ] }
                """).problems());
        game.ticks(3);
        assertEquals(List.of("minecraft:bone"), drops());
        roles.role = "mage";
        roles.smith = 10;
        assertEquals(List.of("minecraft:blaze_rod", "minecraft:iron_ingot"), drops());
        roles.role = "";
        Mob imp = game.call(level -> Mobs.spawnAny(level, "imp", SPOT, 0));
        game.run(level -> imp.hurt(level.damageSources().playerAttack(player), 1));
        game.ticks(3);
        assertFalse(player.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING));
        roles.role = "priest";
        game.run(level -> {
            imp.invulnerableTime = 0;
            imp.hurt(level.damageSources().playerAttack(player), 1);
        });
        game.ticks(3);
        assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING));
    }

    @Test
    void mistakesAndNoSpellwright() throws Exception {
        String problems = game.loadNpcs("a: { role: { type: follower, needs: { class: mge, job-level: { smit: 3 }, nothing: 1 } } }").problems().toString();
        assertTrue(problems.contains("no class called 'mge'. Did you mean 'mage'?"), problems);
        assertTrue(problems.contains("no job called 'smit'. Did you mean 'smith'?"), problems);
        assertTrue(problems.contains("'nothing'"), problems);

        RolesLink.source = null;
        problems = game.loadNpcs(NPCS).problems().toString();
        assertTrue(problems.contains("'class' needs Spellwright 0.1.0-beta.10 or newer"), problems);
        assertEquals(List.of("Fire", "Nobody yet", "Smiths", "Bye"), answers(place("master")), "nobody is locked out");
    }

    @Test
    void theEditorKeepsThem() {
        String yaml = YamlText.entry(NPCS, "master");
        NpcDraft draft = new NpcDraft("master", yaml);
        assertEquals(YamlText.read(NPCS).get("master"), YamlText.read(draft.yaml()).get("master"));
        draft.pages.getFirst().answers.getLast().options().put("needs", YamlText.readFlow("class: mage"));
        assertTrue(draft.yaml().contains("class: mage"), draft.yaml());
    }

    /** The first choice for something that was for everyone. This once crashed the game. */
    @Test
    void theEditorAddsTheFirstOne() {
        for (String role : List.of("{ type: follower }", "follower", "{ type: follower, needs: mage }")) {
            NpcDraft draft = new NpcDraft("helper", "helper:\n  role: " + role + "\n  dialog: { start: { text: Hi, answers: [ Bye ] } }");
            com.example.mobwright.editor.Draft.mapIn(draft.roleOptions(), "needs").put("class", "mage");
            com.example.mobwright.editor.Draft.mapIn(draft.pages.getFirst().answers.getFirst().options(), "needs").put("class", "priest");
            assertTrue(draft.yaml().contains("mage") && draft.yaml().contains("priest"), draft.yaml());
        }
    }

    @Test
    void theExampleInTheReadmeWorks() throws Exception {
        RolesLink.source = null; // it has the names of the real Spellwright
        String readme = java.nio.file.Files.readString(Path.of("../../README.md")).replace("\r", "");
        String example = readme.substring(readme.indexOf("fire_master:"), readme.indexOf("```", readme.indexOf("fire_master:")));
        for (var problem : game.loadNpcs(example).problems()) assertTrue(problem.toString().contains("Spellwright"), problem.toString());
        assertEquals(List.of("I want to learn about fire", "Teach me more", "Goodbye"), answers(place("fire_master")));
        assertEquals(2, ((Role.Trader) Mobs.npcs().get("tool_seller").role()).trades().size());
    }
}
