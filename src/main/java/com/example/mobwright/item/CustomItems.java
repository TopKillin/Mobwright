package com.example.mobwright.item;

import com.example.mobwright.link.ItemwrightLink;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** Telling items apart. Custom items come from the Itemwright mod, if it's installed. */
public final class CustomItems {
    public static boolean isCustom(ItemStack stack) { return ItemwrightLink.idOf(stack) != null; }

    /** Finds more of the same. Custom items count by their id, so a damaged or renamed one is still the same. */
    public static Predicate<ItemStack> like(ItemStack wanted) {
        String id = ItemwrightLink.idOf(wanted);
        if (id != null) return stack -> id.equals(ItemwrightLink.idOf(stack));
        // It has to be exactly the same, so nobody loses the sword they enchanted.
        return stack -> ItemStack.isSameItemSameComponents(stack, wanted);
    }

    private CustomItems() {}
}
