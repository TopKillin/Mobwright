package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The messages that bring models and skins to players. The server says which files there are, the player's game asks for those
 * it doesn't have yet, and then they come in parts. "number" says which list it's about.
 */
public final class FilePayloads {
    public static final int PART_SIZE = 64 * 1024;

    /**
     * @param path where it goes in the game's resources, like "geo/ember_brute.geo.json"
     * @param hash its SHA-1, to see if a player already has the same one
     */
    public record Entry(String path, String hash, int size) {
        static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(256), Entry::path,
                ByteBufCodecs.stringUtf8(40), Entry::hash, ByteBufCodecs.VAR_INT, Entry::size, Entry::new);
    }

    /** Server to client: these are the files. */
    public record Files(int number, List<Entry> files) implements CustomPacketPayload {
        public static final Type<Files> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "files"));
        public static final StreamCodec<ByteBuf, Files> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Files::number,
                Entry.CODEC.apply(ByteBufCodecs.list()), Files::files, Files::new);

        @Override
        public Type<Files> type() { return TYPE; }
    }

    /** Client to server: please send these, by their place in the list. */
    public record Request(int number, List<Integer> files) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "files_request"));
        public static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Request::number,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Request::files, Request::new);

        @Override
        public Type<Request> type() { return TYPE; }
    }

    /** Server to client: the next piece of one file. */
    public record Part(int number, int file, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Part> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "files_part"));
        public static final StreamCodec<ByteBuf, Part> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Part::number,
                ByteBufCodecs.VAR_INT, Part::file, ByteBufCodecs.byteArray(PART_SIZE), Part::bytes, Part::new);

        @Override
        public Type<Part> type() { return TYPE; }
    }

    private FilePayloads() {}
}
