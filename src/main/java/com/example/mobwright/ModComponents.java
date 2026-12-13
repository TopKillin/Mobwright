package com.example.mobwright;

import com.example.mobwright.editor.Picked;
import com.example.mobwright.item.CustomItems;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** "Data components" are the game's way to store things on an item, like its name or damage. */
public final class ModComponents {
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(
            Registries.DATA_COMPONENT_TYPE, MobwrightMod.MODID);

    /** Marks a custom item. */
    public static final Supplier<DataComponentType<CustomItems.Tag>> ITEM = COMPONENTS.registerComponentType("item",
            builder -> builder.persistent(CustomItems.Tag.CODEC).networkSynchronized(CustomItems.Tag.STREAM_CODEC));

    /** On a wand: what it places. */
    public static final Supplier<DataComponentType<Picked>> PICKED = COMPONENTS.registerComponentType("picked",
            builder -> builder.persistent(Picked.CODEC).networkSynchronized(Picked.STREAM_CODEC));

    private ModComponents() {}
}
