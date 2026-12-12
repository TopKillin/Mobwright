package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** The messages for talking to an NPC. "number" says which page it's about. */
public final class DialogPayloads {

    /** Server to client: show this page. */
    public record Show(int number, Component speaker, Component text, List<Component> answers) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "dialog_show"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Show::number,
                ComponentSerialization.STREAM_CODEC, Show::speaker,
                ComponentSerialization.STREAM_CODEC, Show::text,
                ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), Show::answers,
                Show::new);

        @Override
        public Type<Show> type() { return TYPE; }
    }

    /** Server to client: the talk is over. */
    public record Close(int number) implements CustomPacketPayload {
        public static final Type<Close> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "dialog_close"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Close::number, Close::new);

        @Override
        public Type<Close> type() { return TYPE; }
    }

    /** Client to server: the player chose this answer, counted from 0, or walked away (-1). */
    public record Answer(int number, int answer) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "dialog_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Answer::number,
                ByteBufCodecs.VAR_INT, Answer::answer,
                Answer::new);

        @Override
        public Type<Answer> type() { return TYPE; }
    }

    private DialogPayloads() {}
}
