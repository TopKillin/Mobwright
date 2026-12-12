package com.example.mobwright.item;

import com.example.mobwright.ModComponents;
import com.example.mobwright.mob.Mobs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Recognising custom items, and keeping the ones players already have up to date with the files. */
public final class CustomItems {
    /**
     * The note stuck to every custom item.
     *
     * @param version changes when its entry in the file changes
     * @param usable  it does something when you right-click. Players' games need to know this, and they don't have the files
     */
    public record Tag(String id, int version, boolean usable) {
        public static final Codec<Tag> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Tag::id),
                Codec.INT.optionalFieldOf("version", 0).forGetter(Tag::version),
                Codec.BOOL.optionalFieldOf("usable", false).forGetter(Tag::usable)
        ).apply(instance, Tag::new));
        public static final StreamCodec<ByteBuf, Tag> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Tag::id,
                ByteBufCodecs.INT, Tag::version, ByteBufCodecs.BOOL, Tag::usable, Tag::new);
    }

    @Nullable
    private static String idOf(ItemStack stack) {
        Tag tag = stack.get(ModComponents.ITEM.get());
        return tag == null ? null : tag.id();
    }

    public static boolean isCustom(ItemStack stack) { return idOf(stack) != null; }

    /** Null if it's a normal item, or one whose entry was deleted from the files. */
    @Nullable
    public static ItemDefinition definitionOf(ItemStack stack) {
        String id = stack.isEmpty() ? null : idOf(stack);
        return id == null ? null : Mobs.items().get(id);
    }

    /** Finds more of the same. Custom items count by their id, so a damaged or renamed one is still the same. */
    public static Predicate<ItemStack> like(ItemStack wanted) {
        String id = idOf(wanted);
        if (id != null) return stack -> id.equals(idOf(stack));
        // It has to be exactly the same, so nobody loses the sword they enchanted.
        return stack -> ItemStack.isSameItemSameComponents(stack, wanted);
    }

    /** Replaces items that were made from an older version of the file. */
    static void refresh(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack current = player.getInventory().getItem(i);
            ItemStack updated = updated(current);
            if (updated != current) player.getInventory().setItem(i, updated);
        }
    }

    /** The same stack if there's nothing to change. */
    static ItemStack updated(ItemStack old) {
        ItemDefinition definition = definitionOf(old);
        if (definition == null || old.get(ModComponents.ITEM.get()).version() == definition.stack().get(ModComponents.ITEM.get()).version()) return old;
        ItemStack result = definition.stack().copyWithCount(old.getCount());
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : old.getComponentsPatch().entrySet()) {
            DataComponentType<?> type = entry.getKey();
            if (ItemDefinition.FROM_FILE.contains(type) || type == DataComponents.ENCHANTMENTS || entry.getValue().isEmpty()) continue;
            boolean damage = type == DataComponents.DAMAGE;
            if (damage && !result.isDamageableItem()) continue;
            boolean decidedByFile = definition.stack().getComponentsPatch().get(type) != null;
            if (damage || !decidedByFile) copy(type, old.getComponents(), result);
        }
        if (result.isDamageableItem()) result.setDamageValue(Math.min(old.getDamageValue(), result.getMaxDamage() - 1));
        // We can't tell which enchantments the player added, so it keeps the best of both.
        ItemEnchantments before = old.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (!before.isEmpty()) {
            ItemEnchantments.Mutable best = new ItemEnchantments.Mutable(result.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
            before.entrySet().forEach(each -> best.upgrade(each.getKey(), each.getIntValue()));
            result.set(DataComponents.ENCHANTMENTS, best.toImmutable());
        }
        return result;
    }

    private static <T> void copy(DataComponentType<T> type, DataComponentMap from, ItemStack to) { to.set(type, from.get(type)); }

    private CustomItems() {}
}
