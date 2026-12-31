package com.example.mobwright.npc;

import com.example.mobwright.editor.Editing;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.TestServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** NPCs in a running game: what they're like, talking to them and saving changes. */
@ExtendWith(EphemeralTestServerProvider.class)
class NpcTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    private static final String TOM = """
            # Keep me
            tom:
              name: "&6Tom"
              title: Fisher
              health: 30
              equipment: { hand: fishing_rod }
              dialog:
                start:
                  text: Hello {player}
                  answers:
                    - text: Give
                      go-to: second
                      do:
                        - give: { item: bread, amount: 70 }
                        - command: effect give @s speed 100
                    - text: Bye
                second: Enjoy!

            ann:   # Keep me too
              name: Ann
            """;

    @TempDir
    Path folder;
    private TestServer game;

    @BeforeEach
    void setUp(MinecraftServer server) throws Exception {
        game = new TestServer(server, folder);
        game.run(level -> level.setChunkForced(0, 0, true));
        assertEquals(List.of(), game.loadNpcs(TOM).problems());
        game.ticks(3);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private NpcEntity place(String id) {
        NpcEntity npc = game.call(level -> NpcEntity.place(level, Mobs.npcs().get(id), SPOT, 90));
        assertNotNull(npc);
        game.ticks(2);
        return npc;
    }

    private String textShownTo(ServerPlayer player) {
        return game.call(level -> Conversations.current(player) == null ? null : Conversations.current(player).getValue());
    }

    private int click(ServerPlayer player, NpcEntity npc) {
        return game.call(level -> {
            npc.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            return Conversations.current(player) == null ? -1 : Conversations.current(player).getKey();
        });
    }

    @Test
    void looksLikeItsFileAndCantBeHurt() {
        NpcEntity npc = place("tom");
        game.run(level -> {
            assertEquals("Tom", npc.getName().getString());
            assertEquals("Fisher", npc.title().getString());
            assertEquals(30, npc.getHealth());
            assertTrue(npc.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.FISHING_ROD));
            assertFalse(npc.hurt(level.damageSources().generic(), 5));
            npc.setRemainingFireTicks(100);
            level.explode(null, npc.getX() + 1, npc.getY(), npc.getZ(), 4, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
        });
        game.ticks(20);
        assertEquals(30, npc.getHealth());
        assertFalse(npc.isOnFire());
        assertTrue(npc.position().distanceTo(SPOT) < 0.01, "it was pushed to " + npc.position());
        game.run(level -> npc.kill());
        assertFalse(npc.isAlive(), "/kill still works");
    }

    @Test
    void canLookLikeAnyMob() throws Exception {
        assertEquals(List.of(), game.loadNpcs("""
                smith:
                  looks-like: iron_golem
                shepherd:
                  looks-like: minecraft:sheep
                  scale: 2
                """).problems());
        NpcEntity smith = place("smith");
        assertEquals("minecraft:iron_golem", smith.disguise().getString("id"));
        assertEquals(EntityType.IRON_GOLEM.getHeight(), smith.getBbHeight(), 0.01);
        assertEquals(EntityType.IRON_GOLEM.getWidth(), smith.getBbWidth(), 0.01);
        NpcEntity shepherd = place("shepherd");
        assertEquals(EntityType.SHEEP.getHeight() * 2, shepherd.getBbHeight(), 0.01);
        assertTrue(shepherd.disguise().contains("Color"), "what makes this sheep different from others: " + shepherd.disguise());

        // It keeps the same look when the world is loaded again, or when its file is read again.
        CompoundTag look = shepherd.disguise().copy();
        look.putByte("Color", (byte) 11);
        NpcEntity loaded = game.call(level -> {
            shepherd.setDisguise(look);
            CompoundTag saved = new CompoundTag();
            assertTrue(shepherd.save(saved));
            shepherd.discard();
            NpcEntity again = (NpcEntity) EntityType.loadEntityRecursive(saved, level, entity -> entity);
            level.addFreshEntity(again);
            return again;
        });
        game.loadNpcs("smith: { looks-like: iron_golem }\nshepherd: { looks-like: sheep, scale: 2 }");
        game.ticks(3);
        assertEquals(look, loaded.disguise());
        assertEquals(EntityType.SHEEP.getHeight() * 2, loaded.getBbHeight(), 0.01);

        game.loadNpcs("smith: { name: Smith }\nshepherd: { looks-like: pig }");
        game.ticks(3);
        assertTrue(smith.disguise().isEmpty());
        assertEquals(1.8, smith.getBbHeight(), 0.01);
        assertEquals("minecraft:pig", loaded.disguise().getString("id"));
        assertTrue(game.loadNpcs("smith: { looks-like: arrow }").problems().toString().contains("isn't a mob"));
        assertTrue(game.loadNpcs("smith: { looks-like: iron_golm }").problems().toString().contains("Did you mean 'iron_golem'?"));
    }

    @Test
    void everyMobCanBeALook() {
        game.run(level -> {
            for (EntityType<?> type : Disguise.all()) {
                assertTrue(Disguise.isOf(Disguise.create(level, type, SPOT), type), () -> EntityType.getKey(type).toString());
            }
            assertFalse(Disguise.all().contains(EntityType.PLAYER));
            assertFalse(Disguise.all().contains(EntityType.ARROW));
        });
        game.ticks(2);
        game.run(level -> level.getAllEntities().forEach(entity -> fail("this shouldn't be in the world: " + entity)));
    }

    @Test
    void whatTheySayCanHaveCodes() {
        NpcEntity npc = place("tom");
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.run(level -> assertEquals("Hi " + player.getGameProfile().getName() + ", I'm Tom. You have 20 health",
                Conversations.fillIn("&aHi {player}, I'm %caster:name%. You have %player:health% health", player, npc).getString()));
    }

    @Test
    void talkingWalksThroughThePages() {
        NpcEntity npc = place("tom");
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        int number = click(player, npc);
        assertEquals("Hello {player}", textShownTo(player));
        assertSame(player, game.call(level -> Conversations.listenerOf(npc)));

        game.run(level -> {
            Conversations.answer(player, number, 0);
            Conversations.answer(player, number, 0); // a double click
        });
        assertEquals("Enjoy!", textShownTo(player));
        game.ticks(3);
        game.run(level -> {
            assertEquals(70, player.getInventory().countItem(Items.BREAD));
            assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "the command ran as the player");
            Conversations.answer(player, Conversations.current(player).getKey(), 5); // no such answer
        });
        assertNull(textShownTo(player));
        assertNull(game.call(level -> Conversations.listenerOf(npc)));
    }

    @Test
    void walkingAwayEndsTheTalk() {
        NpcEntity npc = place("tom");
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        int number = click(player, npc);
        game.run(level -> {
            player.setPos(SPOT.add(20, 0, 0));
            Conversations.answer(player, number, 0);
        });
        assertNull(textShownTo(player));
        game.ticks(3);
        game.run(level -> assertEquals(0, player.getInventory().countItem(Items.BREAD), "too far away to get anything"));
    }

    @Test
    void itemsCantBeUsedOnIt() {
        NpcEntity npc = place("tom");
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.run(level -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
            assertTrue(npc.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND).consumesAction());
            assertTrue(npc.interactAt(player, Vec3.ZERO, InteractionHand.OFF_HAND).consumesAction());
            assertFalse(npc.isLeashed());
        });
    }

    @Test
    void isTheSameAfterSavingAndLoading() {
        NpcEntity npc = place("tom");
        game.run(level -> {
            CompoundTag tag = new CompoundTag();
            assertTrue(npc.save(tag));
            npc.discard();
            Entity loaded = EntityType.create(tag, level).orElseThrow();
            assertTrue(level.addFreshEntity(loaded));
            assertEquals("tom", ((NpcEntity) loaded).npcId());
            assertEquals(90, loaded.getYRot(), 0.1);
            assertEquals("Fisher", ((NpcEntity) loaded).title().getString());
        });
    }

    @Test
    void wanderingStaysNearItsPlace() throws Exception {
        game.loadNpcs("walker:\n  name: W\n  wander: 4\nstill:\n  name: S\n");
        NpcEntity walker = place("walker");
        NpcEntity still = place("still");
        double farthest = 0;
        for (int i = 0; i < 300; i++) {
            game.ticks(5);
            farthest = Math.max(farthest, walker.position().distanceTo(SPOT));
        }
        assertTrue(farthest > 1 && farthest < 8, "walked " + farthest + " blocks away");
        assertTrue(still.position().distanceTo(SPOT) < 0.01);
    }

    @Test
    void savingChangesTheFileAndTheWorld() throws Exception {
        NpcEntity npc = place("tom");
        game.run(level -> {
            NpcDraft draft = new NpcDraft("tom", "tom:\n  name: Tom\n  title: Fisher\n  dialog: Hi\n");
            draft.setText("name", "&aTim");
            draft.setText("title", "");
            draft.setGear("head", "iron_helmet");
            draft.setFlag("slim", true, false);
            assertEquals(List.of(), Editing.write(EntryKind.NPC, "tom", draft.yaml(), level.registryAccess()));
            Mobs.reload(level.getServer());
            assertEquals("Tim", npc.getName().getString());
            assertEquals("", npc.title().getString());
            assertTrue(npc.isSlim());
            assertTrue(npc.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET));
        });
        String file = Files.readString(folder.resolve("npcs/test.yml"));
        assertTrue(file.startsWith("# Keep me\ntom:\n"), file);
        assertTrue(file.endsWith("\nann:   # Keep me too\n  name: Ann\n"), file);
    }

    @Test
    void mistakesAreNotSaved() throws Exception {
        String before = Files.readString(folder.resolve("npcs/test.yml"));
        game.run(level -> {
            assertProblem("scale: must be between", "tom:\n  scale: 50\n", level);
            assertProblem("no page called 'nowhere'", "tom:\n  dialog:\n    start: { text: a, answers: [ { text: b, go-to: nowhere } ] }\n", level);
            assertProblem("strange", "tom:\n  name: a\nann:\n  name: hacked\n", level);
            assertProblem("strange", "", level);
            assertTrue(Editing.write(EntryKind.NPC, "../evil", "../evil:\n  name: a\n", level.registryAccess()).getFirst().contains("ids"));
            assertTrue(Editing.write(EntryKind.NPC, "tom", "x".repeat(Editing.MAX_LENGTH + 1), level.registryAccess()).getFirst().contains("too big"));
        });
        assertEquals(before, Files.readString(folder.resolve("npcs/test.yml")));
        assertFalse(Files.exists(folder.resolve("evil.yml")));
    }

    private static void assertProblem(String expected, String yaml, net.minecraft.server.level.ServerLevel level) {
        String problems = Editing.write(EntryKind.NPC, "tom", yaml, level.registryAccess()).toString();
        assertTrue(problems.contains(expected), problems);
    }

    @Test
    void onlyAdminsCanSave() throws Exception {
        String before = Files.readString(folder.resolve("npcs/test.yml"));
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            assertFalse(Editing.mayEdit(player));
            Editing.save(player, EntryKind.NPC, "tom", "tom:\n  name: hacked\n");
        });
        assertEquals(before, Files.readString(folder.resolve("npcs/test.yml")));
    }

    @Test
    void createsANewFile() {
        game.run(level -> {
            assertEquals(List.of(), Editing.create(EntryKind.NPC, "night_guard", "", level.registryAccess()));
            Mobs.reload(level.getServer());
            assertEquals("Night guard", Mobs.npcs().get("night_guard").name().getString());
            assertFalse(Editing.create(EntryKind.NPC, "night_guard", "", level.registryAccess()).isEmpty());
            assertFalse(Editing.create(EntryKind.NPC, "tom", "", level.registryAccess()).isEmpty());
        });
        assertTrue(Files.exists(folder.resolve("npcs/night_guard.yml")));
    }

    @Test
    void draftKeepsWhatItDoesntKnow() {
        NpcDraft draft = new NpcDraft("a", YAML_WITH_ACTIONS);
        assertEquals(YAML_WITH_ACTIONS, draft.yaml());
        NpcDraft.Page start = draft.pages.getFirst();
        assertNull(start.answers.getFirst().command(), "does more than one thing");
        assertEquals("give @s bread", start.answers.get(1).command());

        assertFalse(draft.rename(start, "begin"), "start has to stay start");
        assertFalse(draft.rename(draft.pages.get(1), "start"));
        assertTrue(draft.rename(draft.pages.get(1), "middle"));
        assertEquals("middle", start.answers.getFirst().goTo);
        draft.remove(draft.pages.get(1));
        assertEquals("", start.answers.getFirst().goTo);
        start.answers.get(1).setCommand("");
        assertFalse(draft.yaml().contains("give @s"));
        assertTrue(draft.yaml().contains("heal"));
        draft.remove(start);
        assertFalse(draft.yaml().contains("dialog"));
    }

    private static final String YAML_WITH_ACTIONS = """
            a:
              name: A
              later: something new
              dialog:
                start:
                  text: |-
                    Two
                    lines
                  answers:
                    - text: One
                      go-to: two
                      do:
                        - heal: 5
                        - wait: 1
                    - text: Two
                      do:
                        - command: give @s bread
                two:
                  text: Second
            """;

    @Test
    void npcsHaveSkills() throws Exception {
        assertEquals(List.of(), game.loadNpcs("""
                mage:
                  can-be-hurt: true
                  keep-distance: 8
                  role: { type: guard, damage: 0 }
                  skills:
                    - { when: spawn, do: [ phase: calm ] }
                    - { when: timer, every: 0.2, target: target, do: [ effect: { id: glowing, seconds: 5 } ] }
                    - { when: fight, do: [ phase: angry ] }
                    - { when: hurt, once: true, target: self, do: [ effect: { id: speed, seconds: 60 } ] }
                    - { when: interact, target: other, do: [ effect: { id: luck, seconds: 5 } ] }
                    - { when: death, target: attacker, do: [ effect: { id: slowness, seconds: 5 } ] }
                """).problems());
        NpcEntity mage = place("mage");
        ServerPlayer player = game.addPlayer(SPOT.add(2, 0, 0));
        game.ticks(2);
        assertEquals("calm", mage.memory().phase());
        game.run(level -> mage.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND));
        game.ticks(3);
        assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.LUCK));

        var zombie = game.call(level -> {
            var mob = EntityType.HUSK.create(level);
            mob.moveTo(SPOT.add(0, 0, 5));
            mob.setNoAi(true);
            level.addFreshEntity(mob);
            return mob;
        });
        game.ticks(40);
        assertTrue(zombie.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "it cast on who it fights");
        assertEquals("angry", mage.memory().phase());
        game.ticks(60);
        assertTrue(mage.distanceTo(zombie) > 5, "it stepped back: " + mage.distanceTo(zombie));

        for (int i = 0; i < 2; i++) {
            game.run(level -> {
                mage.invulnerableTime = 0;
                mage.hurt(level.damageSources().mobAttack(zombie), 1);
            });
            game.ticks(3);
            assertEquals(i == 0, mage.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "only once");
            game.run(level -> mage.removeAllEffects());
        }
        // Saved with the world.
        NpcEntity copy = game.call(level -> {
            CompoundTag tag = new CompoundTag();
            mage.saveWithoutId(tag);
            NpcEntity other = new NpcEntity(com.example.mobwright.ModEntities.NPC.get(), level);
            other.load(tag);
            return other;
        });
        assertEquals("angry", copy.memory().phase());
        assertTrue(copy.memory().hasUsed(copy.definition().skills().get(3)));
        game.run(level -> mage.hurt(level.damageSources().mobAttack(zombie), 1000));
        game.ticks(3);
        assertTrue(zombie.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN));
        assertTrue(game.loadNpcs("mage: { skills: [ { when: alert, do: [ heal: 1 ] } ] }").problems().toString().contains("'alert' isn't something"), "no senses");
    }

    @Test
    void theEditorAddsSpells() throws Exception {
        NpcDraft draft = new NpcDraft("ann", "ann: { name: Ann, dialog: Hi }");
        draft.addSpell("fireball", "timer");
        draft.addSpell("heal", "interact");
        draft.addSpell("lightning", "hurt");
        assertEquals("timer every 5s: cast fireball", com.example.mobwright.skill.SkillParts.describe(draft.skills().getFirst()));
        String yaml = draft.yaml();
        assertTrue(yaml.contains("cooldown: 3") && yaml.contains("keep-distance: 8"), yaml);
        // Spellwright isn't here, so all it can complain about is that.
        var problems = game.loadNpcs(yaml).problems();
        assertTrue(problems.stream().allMatch(problem -> problem.toString().contains("Spellwright")), problems.toString());
        assertEquals(3, Mobs.npcs().get("ann").skills().size());
        for (int i = 0; i < 3; i++) draft.removeSkill(0);
        assertFalse(draft.yaml().contains("skills"));
    }
}
