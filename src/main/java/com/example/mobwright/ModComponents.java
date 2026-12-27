package com.example.mobwright;

import com.example.mobwright.editor.Picked;
import com.example.mobwright.link.ItemwrightLink;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.fml.ModList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** "Data components" are the game's way to store things on an item, like its name or damage. */
public final class ModComponents {
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(
            Registries.DATA_COMPONENT_TYPE, MobwrightMod.MODID);

    static {
        // Marked the custom items of older versions. Itemwright knows them by this name too. Without that mod it still has
        // to exist, or the game would throw those items away when it loads the world.
        if (!ModList.get().isLoaded(ItemwrightLink.MOD)) {
            COMPONENTS.<CompoundTag>registerComponentType("item", builder -> builder.persistent(CompoundTag.CODEC).networkSynchronized(ByteBufCodecs.COMPOUND_TAG));
        }
    }

    /** On a wand: what it places. */
    public static final Supplier<DataComponentType<Picked>> PICKED = COMPONENTS.registerComponentType("picked",
            builder -> builder.persistent(Picked.CODEC).networkSynchronized(Picked.STREAM_CODEC));

    private ModComponents() {}
}
