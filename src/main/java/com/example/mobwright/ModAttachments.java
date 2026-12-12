package com.example.mobwright;

import com.example.mobwright.mob.MobData;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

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

    private ModAttachments() {}
}
