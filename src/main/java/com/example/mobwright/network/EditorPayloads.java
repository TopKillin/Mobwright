package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.editor.EntryKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import java.util.List;
import java.util.Map;

/** The messages for the manager and the editors. "yaml" is one mob or NPC just like it's written in its file. */
public final class EditorPayloads {
    private static final StreamCodec<io.netty.buffer.ByteBuf, String> LONG_TEXT = ByteBufCodecs.stringUtf8(262144);

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, name));
    }

    private static final StreamCodec<io.netty.buffer.ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
    /** Names, and what each of them is. */
    private static final StreamCodec<io.netty.buffer.ByteBuf, Map<String, String>> DESCRIBED =
            ByteBufCodecs.map(java.util.LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8);

    // ------------------------------------------------------------------ editing one

    /**
     * Server to client: open the editor.
     *
     * @param factions the ones to choose from
     * @param skills   the skills in the skills folder, and in short what each does
     * @param spells   the spells from the Spellwright mod, and what each is. Empty without that mod
     * @param classes  the classes of that mod, and what they are called
     * @param jobs     and its jobs
     */
    public record Open(EntryKind kind, String id, String file, String yaml, List<String> factions, Map<String, String> skills,
                       Map<String, String> spells, Map<String, String> classes, Map<String, String> jobs) implements CustomPacketPayload {
        public static final Type<Open> TYPE = EditorPayloads.type("editor_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.of((buffer, open) -> {
            EntryKind.STREAM_CODEC.encode(buffer, open.kind);
            buffer.writeUtf(open.id);
            buffer.writeUtf(open.file);
            LONG_TEXT.encode(buffer, open.yaml);
            NAMES.encode(buffer, open.factions);
            DESCRIBED.encode(buffer, open.skills);
            DESCRIBED.encode(buffer, open.spells);
            DESCRIBED.encode(buffer, open.classes);
            DESCRIBED.encode(buffer, open.jobs);
        }, buffer -> new Open(EntryKind.STREAM_CODEC.decode(buffer), buffer.readUtf(), buffer.readUtf(), LONG_TEXT.decode(buffer),
                NAMES.decode(buffer), DESCRIBED.decode(buffer), DESCRIBED.decode(buffer), DESCRIBED.decode(buffer), DESCRIBED.decode(buffer)));

        @Override
        public Type<Open> type() { return TYPE; }
    }

    /** Client to server: which spells are there now? For when the player comes back from the Spell Forge. */
    public record AskSpells() implements CustomPacketPayload {
        public static final Type<AskSpells> TYPE = EditorPayloads.type("editor_ask_spells");
        public static final StreamCodec<RegistryFriendlyByteBuf, AskSpells> CODEC = StreamCodec.unit(new AskSpells());

        @Override
        public Type<AskSpells> type() { return TYPE; }
    }

    /** Server to client: the answer. */
    public record Spells(Map<String, String> spells) implements CustomPacketPayload {
        public static final Type<Spells> TYPE = EditorPayloads.type("editor_spells");
        public static final StreamCodec<RegistryFriendlyByteBuf, Spells> CODEC = StreamCodec.composite(DESCRIBED, Spells::spells, Spells::new);

        @Override
        public Type<Spells> type() { return TYPE; }
    }

    /** Client to server: save this. */
    public record Save(EntryKind kind, String id, String yaml) implements CustomPacketPayload {
        public static final Type<Save> TYPE = EditorPayloads.type("editor_save");
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.composite(
                EntryKind.STREAM_CODEC, Save::kind, ByteBufCodecs.STRING_UTF8, Save::id, LONG_TEXT, Save::yaml, Save::new);

        @Override
        public Type<Save> type() { return TYPE; }
    }

    /** Server to client: whether it was saved. Even then there can be problems that are good to know about. */
    public record SaveResult(EntryKind kind, String id, boolean saved, List<String> problems) implements CustomPacketPayload {
        public static final Type<SaveResult> TYPE = EditorPayloads.type("editor_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveResult> CODEC = StreamCodec.composite(
                EntryKind.STREAM_CODEC, SaveResult::kind, ByteBufCodecs.STRING_UTF8, SaveResult::id, ByteBufCodecs.BOOL, SaveResult::saved,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SaveResult::problems, SaveResult::new);

        @Override
        public Type<SaveResult> type() { return TYPE; }
    }

    /** Client to server: what does this mob look like? */
    public record AskLook(String mob) implements CustomPacketPayload {
        public static final Type<AskLook> TYPE = EditorPayloads.type("editor_ask_look");
        public static final StreamCodec<RegistryFriendlyByteBuf, AskLook> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, AskLook::mob, AskLook::new);

        @Override
        public Type<AskLook> type() { return TYPE; }
    }

    /** Server to client: the answer, see {@link com.example.mobwright.npc.Disguise}. */
    public record Look(String mob, CompoundTag look) implements CustomPacketPayload {
        public static final Type<Look> TYPE = EditorPayloads.type("editor_look");
        public static final StreamCodec<RegistryFriendlyByteBuf, Look> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Look::mob, ByteBufCodecs.COMPOUND_TAG, Look::look, Look::new);

        @Override
        public Type<Look> type() { return TYPE; }
    }

    // ------------------------------------------------------------------ the manager

    /**
     * One line in the manager.
     *
     * @param look the normal mob it looks like, or empty for a player's skin
     * @param gear empty, or as long as {@link com.example.mobwright.editor.Manager#GEAR}
     */
    public record Entry(EntryKind kind, String id, Component name, String file, String look, String model, String skin,
                        String playerSkin, boolean slim, List<ItemStack> gear) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.of((buffer, entry) -> {
            EntryKind.STREAM_CODEC.encode(buffer, entry.kind);
            buffer.writeUtf(entry.id);
            ComponentSerialization.STREAM_CODEC.encode(buffer, entry.name);
            for (String text : List.of(entry.file, entry.look, entry.model, entry.skin, entry.playerSkin)) buffer.writeUtf(text);
            buffer.writeBoolean(entry.slim);
            ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(buffer, entry.gear);
        }, buffer -> new Entry(EntryKind.STREAM_CODEC.decode(buffer), buffer.readUtf(), ComponentSerialization.STREAM_CODEC.decode(buffer),
                buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readBoolean(),
                ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(buffer)));
    }

    /**
     * Server to client: everything there is.
     *
     * @param open    false if it's only news for a manager that's already open
     * @param message what just happened, or empty
     */
    public record Manager(boolean open, String message, boolean good, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Manager> TYPE = EditorPayloads.type("manager");
        public static final StreamCodec<RegistryFriendlyByteBuf, Manager> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Manager::open, ByteBufCodecs.STRING_UTF8, Manager::message, ByteBufCodecs.BOOL, Manager::good,
                Entry.CODEC.apply(ByteBufCodecs.list()), Manager::entries, Manager::new);

        @Override
        public Type<Manager> type() { return TYPE; }
    }

    /** Server to client: ask the player for the name of a new mob with this base. */
    public record OfferNew(String base) implements CustomPacketPayload {
        public static final Type<OfferNew> TYPE = EditorPayloads.type("manager_offer_new");
        public static final StreamCodec<RegistryFriendlyByteBuf, OfferNew> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, OfferNew::base, OfferNew::new);

        @Override
        public Type<OfferNew> type() { return TYPE; }
    }

    public enum Action { SHOW, EDIT, PLACE, PICK, CREATE, COPY, DELETE }

    /**
     * Client to server: a button was pressed.
     *
     * @param other for CREATE the base of a mob, and for COPY the id of the new one
     */
    public record Act(Action action, EntryKind kind, String id, String other) implements CustomPacketPayload {
        public static final Type<Act> TYPE = EditorPayloads.type("manager_act");
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(Action.class), Act::action, EntryKind.STREAM_CODEC, Act::kind,
                ByteBufCodecs.STRING_UTF8, Act::id, ByteBufCodecs.STRING_UTF8, Act::other, Act::new);

        @Override
        public Type<Act> type() { return TYPE; }
    }

    private EditorPayloads() {}
}
