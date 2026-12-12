package com.example.mobwright;

import com.example.mobwright.mob.MobData;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** "Data attachments" are NeoForge's way to stick extra data onto mobs, players, chunks and so on. */
public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MobwrightMod.MODID);

    /** Marks a custom mob. Saved with the world, only known to the server. */
    public static final Supplier<AttachmentType<MobData>> MOB = ATTACHMENT_TYPES.register("mob",
            () -> AttachmentType.builder(() -> new MobData("")).serialize(MobData.CODEC).build());

    /** The name of the mob's Blockbench model, or empty. Sent to players, not saved: it comes from the mob file. */
    public static final Supplier<AttachmentType<String>> MODEL = ATTACHMENT_TYPES.register("model",
            () -> AttachmentType.builder(() -> "").sync(ByteBufCodecs.STRING_UTF8).build());

    /** On a summoned mob: who summoned it. Saved. */
    public static final Supplier<AttachmentType<UUID>> MASTER = ATTACHMENT_TYPES.register("master",
            () -> AttachmentType.builder(() -> new UUID(0, 0)).serialize(UUIDUtil.CODEC).build());

    /** On a normal mob that the world just made by itself, until the spawn rules have had a look at it. */
    public static final Supplier<AttachmentType<Boolean>> NATURAL = ATTACHMENT_TYPES.register("natural",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());

    /** On players: their reputation with every faction they've dealt with. Saved, also after dying. */
    public static final Supplier<AttachmentType<Map<String, Integer>>> REPUTATION = ATTACHMENT_TYPES.register("reputation",
            () -> AttachmentType.builder(() -> Map.<String, Integer>of()).serialize(Codec.unboundedMap(Codec.STRING, Codec.INT))
                    .copyOnDeath().build());

    private ModAttachments() {}
}
