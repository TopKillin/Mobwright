package com.example.mobwright;

import com.example.mobwright.mob.MobAi;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.patrol.Patrol;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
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

    /** The mob's Blockbench model and how to use it. Sent to players, not saved: it comes from the mob file. */
    public static final Supplier<AttachmentType<ModelLook>> MODEL = ATTACHMENT_TYPES.register("model",
            () -> AttachmentType.builder(() -> ModelLook.NONE).sync(ModelLook.CODEC).build());

    /** On a custom mob with its own behaviour: what we changed. Not saved. */
    public static final Supplier<AttachmentType<MobAi.Changes>> AI_CHANGES = ATTACHMENT_TYPES.register("ai_changes",
            () -> AttachmentType.builder(MobAi.Changes::new).build());

    /** On a summoned mob: who summoned it. Saved. */
    public static final Supplier<AttachmentType<UUID>> MASTER = ATTACHMENT_TYPES.register("master",
            () -> AttachmentType.builder(() -> new UUID(0, 0)).serialize(UUIDUtil.CODEC).build());

    /** On a mob that follows another one in its pack. Its leader is its master. Saved. */
    public static final Supplier<AttachmentType<Boolean>> PACK = ATTACHMENT_TYPES.register("pack",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());

    /** On a mob with senses: what it knows about the players around it. Not saved. */
    public static final Supplier<AttachmentType<com.example.mobwright.stealth.Awareness>> AWARENESS = ATTACHMENT_TYPES.register("awareness",
            () -> AttachmentType.builder(com.example.mobwright.stealth.Awareness::new).build());

    /** On a mob that walks a patrol route. Saved. */
    public static final Supplier<AttachmentType<Patrol>> PATROL = ATTACHMENT_TYPES.register("patrol",
            () -> AttachmentType.builder(() -> new Patrol("")).serialize(Patrol.CODEC).build());

    /** On a normal mob that the world just made by itself, until the spawn rules have had a look at it. */
    public static final Supplier<AttachmentType<Boolean>> NATURAL = ATTACHMENT_TYPES.register("natural",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());

    /** On players: their reputation with every faction they've dealt with. Saved, also after dying. */
    public static final Supplier<AttachmentType<Map<String, Integer>>> REPUTATION = ATTACHMENT_TYPES.register("reputation",
            () -> AttachmentType.builder(() -> Map.<String, Integer>of()).serialize(Codec.unboundedMap(Codec.STRING, Codec.INT))
                    .copyOnDeath().build());

    private ModAttachments() {}
}
