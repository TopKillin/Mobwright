package com.example.mobwright.npc;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.network.DialogPayloads;
import com.example.mobwright.skill.SkillRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who is talking to which NPC. The player's game only shows the text and says which button was pressed.
 * Everything that counts happens here, so a hacked game can't choose an answer that isn't there.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class Conversations {
    private static final double MAX_DISTANCE = 8;

    /**
     * @param page   kept here instead of looked up by name, so a change to the file can't mix up the answers
     * @param number goes up with every page shown, so a double click doesn't also answer the next page
     */
    private record Talk(ServerPlayer player, NpcEntity npc, Dialog dialog, Dialog.Page page, int number) {
        boolean isOver() {
            return player.isRemoved() || !player.isAlive() || player.hasDisconnected() || npc.isRemoved() || !npc.isAlive()
                    || player.level() != npc.level() || player.distanceToSqr(npc) > MAX_DISTANCE * MAX_DISTANCE;
        }
    }

    /** By player. The newest talk is last. */
    private static final Map<UUID, Talk> TALKS = new LinkedHashMap<>();
    private static int lastNumber;

    /** Does nothing if the NPC has nothing to say. */
    public static void begin(ServerPlayer player, NpcEntity npc) {
        NpcDefinition definition = npc.definition();
        if (definition == null || definition.dialog() == null) return;
        show(player, npc, definition.dialog(), definition.dialog().start());
    }

    private static void show(ServerPlayer player, NpcEntity npc, Dialog dialog, Dialog.Page page) {
        Talk talk = new Talk(player, npc, dialog, page, ++lastNumber);
        TALKS.remove(player.getUUID());
        TALKS.put(player.getUUID(), talk);
        PacketDistributor.sendToPlayer(player, new DialogPayloads.Show(talk.number(), npc.getDisplayName(),
                fillIn(page.text(), player, npc),
                page.answers().stream().map(answer -> fillIn(answer.text(), player, npc)).toList()));
    }

    private static Component fillIn(String text, ServerPlayer player, NpcEntity npc) {
        return TextColors.parse(text.replace("{player}", player.getGameProfile().getName())
                .replace("{npc}", npc.getDisplayName().getString()));
    }

    /** @param answer the number of the button, from 0. Anything else ends the talk */
    public static void answer(ServerPlayer player, int number, int answer) {
        Talk talk = TALKS.get(player.getUUID());
        if (talk == null || talk.number() != number) return;
        if (talk.isOver() || answer < 0 || answer >= talk.page().answers().size()) {
            end(talk);
            return;
        }
        Dialog.Answer chosen = talk.page().answers().get(answer);
        SkillRunner.run(talk.npc(), player, chosen.steps());
        if (chosen.goTo() == null) end(talk);
        else show(player, talk.npc(), talk.dialog(), talk.dialog().pages().get(chosen.goTo()));
    }

    private static void end(Talk talk) {
        TALKS.remove(talk.player().getUUID());
        if (!talk.player().hasDisconnected()) {
            PacketDistributor.sendToPlayer(talk.player(), new DialogPayloads.Close(talk.number()));
        }
    }

    /** For tests: the number and text of the page this player sees, or null. */
    @Nullable
    static Map.Entry<Integer, String> current(ServerPlayer player) {
        Talk talk = TALKS.get(player.getUUID());
        return talk == null ? null : Map.entry(talk.number(), talk.page().text());
    }

    /** The player this NPC is talking to. With several at once, the one who spoke last. */
    @Nullable
    public static ServerPlayer listenerOf(NpcEntity npc) {
        ServerPlayer listener = null;
        for (Talk talk : TALKS.values()) {
            if (talk.npc() == npc) listener = talk.player();
        }
        return listener;
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (TALKS.isEmpty()) return;
        TALKS.values().stream().filter(Talk::isOver).toList().forEach(Conversations::end);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        TALKS.clear();
    }

    private Conversations() {}
}
