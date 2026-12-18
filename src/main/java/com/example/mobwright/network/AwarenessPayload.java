package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: what a mob with senses thinks right now, for the "?" or "!" over its head.
 *
 * @param state the number of an {@link com.example.mobwright.stealth.Awareness.State}
 * @param meter from 0 to 10: how close it is to spotting someone
 */
public record AwarenessPayload(int entityId, int state, int meter) implements CustomPacketPayload {
    public static final Type<AwarenessPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "awareness"));

    public static final StreamCodec<ByteBuf, AwarenessPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AwarenessPayload::entityId, ByteBufCodecs.VAR_INT, AwarenessPayload::state,
            ByteBufCodecs.VAR_INT, AwarenessPayload::meter, AwarenessPayload::new);

    @Override
    public Type<AwarenessPayload> type() { return TYPE; }
}
