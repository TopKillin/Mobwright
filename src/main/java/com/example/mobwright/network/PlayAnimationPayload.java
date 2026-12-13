package com.example.mobwright.network;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server to client: "this mob should play this animation from its Blockbench file once". */
public record PlayAnimationPayload(int entityId, String animation) implements CustomPacketPayload {
    public static final Type<PlayAnimationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID, "play_animation"));

    public static final StreamCodec<ByteBuf, PlayAnimationPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayAnimationPayload::entityId,
            ByteBufCodecs.STRING_UTF8, PlayAnimationPayload::animation,
            PlayAnimationPayload::new);

    /** To everyone who can see the mob. Does nothing for mobs without a model. */
    public static void send(LivingEntity mob, String animation) {
        if (!mob.hasData(ModAttachments.MODEL) || mob.getData(ModAttachments.MODEL).isNone()) return;
        PacketDistributor.sendToPlayersTrackingEntity(mob, new PlayAnimationPayload(mob.getId(), animation));
    }

    @Override
    public Type<PlayAnimationPayload> type() { return TYPE; }
}
