package com.example.mobwright.npc;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.network.DialogPayloads;
import com.example.mobwright.network.PlayAnimationPayload;
import com.example.mobwright.skill.SkillRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who is talking to which NPC. The player's game only shows the text and says which button was pressed.
 * Everything that counts happens here, so a hacked game can't choose an answer that isn't there.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class Conversations {
    private static final double MAX_DISTANCE = 8;

    /** One button. It runs after the old page is closed, and may open another. */
    private record Choice(String text, Runnable action) {}

    /**
     * @param choices kept here instead of looked up again, so a change to the file can't mix up the answers
     * @param number  goes up with every page shown, so a double click doesn't also answer the next page
     */
    private record Talk(ServerPlayer player, NpcEntity npc, String text, List<Choice> choices, int number) {
        boolean isOver() {
            return player.isRemoved() || !player.isAlive() || player.hasDisconnected() || npc.isRemoved() || !npc.isAlive()
                    || player.level() != npc.level() || player.distanceToSqr(npc) > MAX_DISTANCE * MAX_DISTANCE;
        }
    }

    /** By player. The newest talk is last. */
    private static final Map<UUID, Talk> TALKS = new LinkedHashMap<>();
    private static int lastNumber;

    /** Does nothing if the NPC has nothing to say or offer. */
    public static void begin(ServerPlayer player, NpcEntity npc) {
        NpcDefinition definition = npc.definition();
        if (definition == null || npc.getTarget() != null) return; // busy fighting
        Faction faction = Factions.of(npc);
        if (faction != null && Factions.standing(player, faction) == Faction.Standing.HOSTILE) {
            player.displayClientMessage(Component.empty().append(npc.getDisplayName()).append(" doesn't want to talk to you"), true);
            return;
        }
        List<Choice> jobChoices = jobChoices(player, npc, definition.role());
        if (definition.dialog() != null) {
            show(player, npc, definition.dialog(), definition.dialog().start(), jobChoices);
        } else if (missing(player, npc, definition.role()) != null) {
            player.displayClientMessage(Component.empty().append(npc.getDisplayName()).append(": " + missing(player, npc, definition.role())), true);
        } else if (definition.role() instanceof Role.Trader trader) {
            Shop.open(player, npc, trader);
        } else if (npc.role() instanceof Role.Worker) { // also one that another mod put to work
            show(player, npc, npc.worker().status(), List.of(new Choice("Goodbye", () -> {})));
        } else if (!jobChoices.isEmpty()) {
            List<Choice> choices = new ArrayList<>(jobChoices);
            choices.add(new Choice("Goodbye", () -> {}));
            show(player, npc, npc.boss() == player ? "Yes?" : "Looking for company?", choices);
        }
    }

    /** Why this player can't use its shop or hire it. Null if they can. Someone who hired it can always send it home. */
    @Nullable
    private static String missing(ServerPlayer player, NpcEntity npc, @Nullable Role role) {
        if (role instanceof Role.Trader trader) return trader.needs().missing(player);
        return role instanceof Role.Follower follower && npc.boss() != player ? follower.needs().missing(player) : null;
    }

    /** What the NPC's job adds to its first page. */
    private static List<Choice> jobChoices(ServerPlayer player, NpcEntity npc, @Nullable Role role) {
        if (missing(player, npc, role) != null) return List.of();
        if (role instanceof Role.Trader trader) return List.of(new Choice(trader.answer(), () -> Shop.open(player, npc, trader)));
        if (role instanceof Role.Worker worker) {
            return List.of(new Choice(worker.answer(), () -> show(player, npc, npc.worker().status(), List.of(new Choice("Goodbye", () -> {})))));
        }
        if (!(role instanceof Role.Follower follower)) return List.of();
        if (npc.boss() == player) {
            return List.of(new Choice(npc.isWaiting() ? "Let's go on" : "Wait here", () -> npc.setWaiting(!npc.isWaiting())),
                    new Choice("You can go home now", npc::dismiss));
        }
        if (npc.isHired()) return List.of();
        ItemStack price = follower.price();
        String cost = price == null ? "" : " (" + price.getCount() + " " + price.getHoverName().getString() + ")";
        return List.of(new Choice(follower.answer() + cost, () -> npc.hire(player, follower)));
    }

    /** @param more choices that come after the page's own answers */
    private static void show(ServerPlayer player, NpcEntity npc, Dialog dialog, Dialog.Page page, List<Choice> more) {
        Faction faction = Factions.of(npc);
        int reputation = faction == null ? 0 : Factions.reputation(player, faction);
        List<Choice> choices = new ArrayList<>();
        for (Dialog.Answer answer : page.answers()) {
            if (reputation < answer.minReputation() || reputation > answer.maxReputation() || !answer.needs().areMet(player)) continue;
            choices.add(new Choice(answer.text(), () -> {
                SkillRunner.run(npc, player, answer.steps());
                if (answer.goTo() == null) return;
                Dialog.Page next = dialog.pages().get(answer.goTo());
                show(player, npc, dialog, next, next == dialog.start() ? jobChoices(player, npc, npc.role()) : List.of());
            }));
        }
        boolean needsGoodbye = choices.isEmpty() && !more.isEmpty();
        choices.addAll(more);
        if (needsGoodbye) choices.add(new Choice("Goodbye", () -> {}));
        show(player, npc, page.text(), choices);
    }

    private static void show(ServerPlayer player, NpcEntity npc, String text, List<Choice> choices) {
        Talk talk = new Talk(player, npc, text, choices, ++lastNumber);
        TALKS.remove(player.getUUID());
        TALKS.put(player.getUUID(), talk);
        PlayAnimationPayload.send(npc, "talk");
        PacketDistributor.sendToPlayer(player, new DialogPayloads.Show(talk.number(), npc.getDisplayName(),
                fillIn(text, player, npc), choices.stream().map(choice -> fillIn(choice.text(), player, npc)).toList()));
    }

    static Component fillIn(String text, ServerPlayer player, NpcEntity npc) {
        return TextColors.parse(Placeholders.fill(text, player, npc, player).replace("{player}", player.getGameProfile().getName())
                .replace("{npc}", npc.getDisplayName().getString()));
    }

    /** @param answer the number of the button, from 0. Anything else ends the talk */
    public static void answer(ServerPlayer player, int number, int answer) {
        Talk talk = TALKS.get(player.getUUID());
        if (talk == null || talk.number() != number) return;
        if (talk.isOver() || answer < 0 || answer >= talk.choices().size()) {
            end(talk);
            return;
        }
        TALKS.remove(player.getUUID());
        talk.choices().get(answer).action().run();
        // It may have opened the next page. If not, the talk is over.
        if (!TALKS.containsKey(player.getUUID())) close(talk);
    }

    private static void end(Talk talk) {
        TALKS.remove(talk.player().getUUID());
        close(talk);
    }

    private static void close(Talk talk) {
        if (!talk.player().hasDisconnected()) {
            PacketDistributor.sendToPlayer(talk.player(), new DialogPayloads.Close(talk.number()));
        }
    }

    /** For tests: the number and text of the page this player sees, or null. */
    @Nullable
    static Map.Entry<Integer, String> current(ServerPlayer player) {
        Talk talk = TALKS.get(player.getUUID());
        return talk == null ? null : Map.entry(talk.number(), talk.text());
    }

    /** For tests: the buttons this player sees. */
    static List<String> choices(ServerPlayer player) {
        Talk talk = TALKS.get(player.getUUID());
        return talk == null ? List.of() : talk.choices().stream().map(Choice::text).toList();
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
