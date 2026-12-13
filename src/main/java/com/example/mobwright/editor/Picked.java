package com.example.mobwright.editor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** On a wand: what it places. */
public record Picked(EntryKind kind, String id) {
    public static final Codec<Picked> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EntryKind.CODEC.fieldOf("kind").forGetter(Picked::kind),
            Codec.STRING.fieldOf("id").forGetter(Picked::id)
    ).apply(instance, Picked::new));
    public static final StreamCodec<ByteBuf, Picked> STREAM_CODEC = StreamCodec.composite(EntryKind.STREAM_CODEC, Picked::kind,
            ByteBufCodecs.STRING_UTF8, Picked::id, Picked::new);
}
