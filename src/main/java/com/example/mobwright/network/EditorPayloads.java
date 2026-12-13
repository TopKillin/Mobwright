package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** The messages for the NPC editor. "yaml" is the NPC just like it's written in its file. */
public final class EditorPayloads {
    private static final StreamCodec<io.netty.buffer.ByteBuf, String> LONG_TEXT = ByteBufCodecs.stringUtf8(262144);

    /** Server to client: open the editor. Factions are the ones to choose from. */
    public record Open(String id, String yaml, List<String> factions) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "editor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Open::id, LONG_TEXT, Open::yaml,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Open::factions, Open::new);

        @Override
        public Type<Open> type() { return TYPE; }
    }

    /** Client to server: save this. */
    public record Save(String id, String yaml) implements CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "editor_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Save::id, LONG_TEXT, Save::yaml, Save::new);

        @Override
        public Type<Save> type() { return TYPE; }
    }

    /** Server to client: it was saved, or if there are problems, it wasn't. */
    public record SaveResult(String id, List<String> problems) implements CustomPacketPayload {
        public static final Type<SaveResult> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "editor_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveResult> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, SaveResult::id,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SaveResult::problems,
                SaveResult::new);

        @Override
        public Type<SaveResult> type() { return TYPE; }
    }

    /** Client to server: what does this mob look like? */
    public record AskLook(String mob) implements CustomPacketPayload {
        public static final Type<AskLook> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "editor_ask_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AskLook> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, AskLook::mob, AskLook::new);

        @Override
        public Type<AskLook> type() { return TYPE; }
    }

    /** Server to client: the answer, see {@link com.example.mobwright.npc.Disguise}. */
    public record Look(String mob, CompoundTag look) implements CustomPacketPayload {
        public static final Type<Look> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "editor_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Look> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Look::mob, ByteBufCodecs.COMPOUND_TAG, Look::look, Look::new);

        @Override
        public Type<Look> type() { return TYPE; }
    }

    private EditorPayloads() {}
}
