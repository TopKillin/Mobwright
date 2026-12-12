package com.example.mobwright.item;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code stats} of an item. A plain number replaces what the normal item has, so "damage: 9" on a sword means it says
 * 9 damage, not 9 more. A percentage comes on top of everything else the wearer has.
 */
final class ItemStats {
    private static final Map<String, Holder<Attribute>> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("damage", Attributes.ATTACK_DAMAGE);
        NAMES.put("attack-speed", Attributes.ATTACK_SPEED);
        NAMES.put("health", Attributes.MAX_HEALTH);
        NAMES.put("armor", Attributes.ARMOR);
        NAMES.put("armor-toughness", Attributes.ARMOR_TOUGHNESS);
        NAMES.put("knockback-resistance", Attributes.KNOCKBACK_RESISTANCE);
        NAMES.put("speed", Attributes.MOVEMENT_SPEED);
        NAMES.put("jump", Attributes.JUMP_STRENGTH);
        NAMES.put("reach", Attributes.ENTITY_INTERACTION_RANGE);
        NAMES.put("mining-speed", Attributes.BLOCK_BREAK_SPEED);
        NAMES.put("luck", Attributes.LUCK);
        NAMES.put("scale", Attributes.SCALE);
    }

    static void read(ConfigNode node, String id, ItemStack stack, EquipmentSlot slot, GameLookup lookup) {
        ConfigNode stats = node.get("stats");
        if (stats == null) return;
        if (!stats.isMap()) {
            stats.error("stats are written like { damage: 9, health: 4, speed: 10% }");
            return;
        }
        List<ItemAttributeModifiers.Entry> entries = new ArrayList<>(stack.getAttributeModifiers().modifiers());
        for (Map.Entry<String, Holder<Attribute>> name : NAMES.entrySet()) {
            ConfigNode.Amount amount = stats.amount(name.getKey());
            if (amount != null) add(entries, name.getValue(), amount, id, slot);
        }
        ConfigNode more = stats.get("attributes");
        if (more != null) {
            if (!more.isMap()) more.error("attributes are written like { generic.step_height: 1 }");
            for (String key : more.keys()) {
                Holder<Attribute> attribute = lookup.find(more.get(key), key, BuiltInRegistries.ATTRIBUTE, "attribute");
                ConfigNode.Amount amount = more.amount(key);
                if (attribute != null && amount != null) add(entries, attribute, amount, id, slot);
            }
        }
        stats.finish();
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(List.copyOf(entries), true));
    }

    private static void add(List<ItemAttributeModifiers.Entry> entries, Holder<Attribute> attribute, ConfigNode.Amount amount,
                            String id, EquipmentSlot slot) {
        boolean total = !amount.percent();
        if (total) entries.removeIf(entry -> entry.attribute().is(attribute) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE);
        // The game adds these two to what an empty hand has: 1 damage and 4 attack speed.
        boolean weapon = total && slot == EquipmentSlot.MAINHAND;
        ResourceLocation usual = !weapon ? null : attribute.is(Attributes.ATTACK_DAMAGE) ? Item.BASE_ATTACK_DAMAGE_ID
                : attribute.is(Attributes.ATTACK_SPEED) ? Item.BASE_ATTACK_SPEED_ID : null;
        double value = total ? amount.number() : amount.number() / 100;
        if (usual != null) value -= attribute.is(Attributes.ATTACK_DAMAGE) ? 1 : 4;
        // Every modifier on a player needs its own name, or one item would switch off another.
        ResourceLocation name = usual != null ? usual : ResourceLocation.fromNamespaceAndPath(MobwrightMod.MODID,
                id + "/" + attribute.unwrapKey().orElseThrow().location().getPath() + (total ? "" : "_percent"));
        entries.add(new ItemAttributeModifiers.Entry(attribute, new AttributeModifier(name, value,
                total ? AttributeModifier.Operation.ADD_VALUE : AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.bySlot(slot)));
    }

    private ItemStats() {}
}
