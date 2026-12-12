package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: "this mob should play this animation from its Blockbench file once". */
public record PlayAnimationPayload(int entityId, String animation) implements CustomPacketPayload {
    public static final Type<PlayAnimationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "play_animation"));

    public static final StreamCodec<ByteBuf, PlayAnimationPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayAnimationPayload::entityId,
            ByteBufCodecs.STRING_UTF8, PlayAnimationPayload::animation,
            PlayAnimationPayload::new);

    @Override
    public Type<PlayAnimationPayload> type() { return TYPE; }
}
