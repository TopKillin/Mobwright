package com.example.mobwright;

import com.example.mobwright.editor.WandItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The only new item this mod adds. Custom items are normal Minecraft items underneath. */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MobwrightMod.MODID);

    public static final DeferredItem<WandItem> WAND = ITEMS.registerItem("wand", WandItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));

    static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(WAND.get());
    }

    private ModItems() {}
}
