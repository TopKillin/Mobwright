package com.example.mobwright;

import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** The things this mod adds to the world. NPCs are the only new creature: custom mobs are normal Minecraft mobs underneath. */
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MobwrightMod.MODID);

    /** As big as a player. */
    public static final Supplier<EntityType<NpcEntity>> NPC = ENTITY_TYPES.register("npc",
            () -> EntityType.Builder.<NpcEntity>of(NpcEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).build("npc"));

    /** Told to players every tick, because projectiles are fast. */
    public static final Supplier<EntityType<EffectEntity>> EFFECT = ENTITY_TYPES.register("effect",
            () -> EntityType.Builder.<EffectEntity>of(EffectEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).noSave().noSummon().fireImmune().clientTrackingRange(8).updateInterval(1).build("effect"));

    static void addAttributes(EntityAttributeCreationEvent event) {
        event.put(NPC.get(), NpcEntity.createAttributes().build());
    }

    private ModEntities() {}
}
