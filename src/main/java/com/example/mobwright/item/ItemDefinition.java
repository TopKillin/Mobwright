package com.example.mobwright.item;

import com.example.mobwright.ModComponents;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.skill.Trigger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * One item from config/mobwright/items.
 *
 * @param stack  one of it, finished. Make copies, never give this one away
 * @param slot   where it has to be for its skills and stats to work
 * @param skills what it can do
 */
public record ItemDefinition(String id, String file, ItemStack stack, EquipmentSlot slot, List<Skill> skills) {
    /** What the file decides. Everything else on an item, like damage or the name from an anvil, belongs to the player. */
    static final Set<DataComponentType<?>> FROM_FILE = Set.of(DataComponents.ITEM_NAME, DataComponents.LORE,
            DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.UNBREAKABLE, DataComponents.MAX_DAMAGE, DataComponents.MAX_STACK_SIZE,
            DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.RARITY, DataComponents.CUSTOM_MODEL_DATA,
            DataComponents.FIRE_RESISTANT, DataComponents.FOOD, ModComponents.ITEM.get());

    public boolean hasSkill(Trigger trigger) { return skills.stream().anyMatch(skill -> skill.trigger() == trigger); }

    /**
     * Problems are noted on the node, and then the result must not be used.
     *
     * @param withSkills false for the first look at the files. That one is only there so that everything can use every
     *                   item, no matter in which order they are written
     */
    @Nullable
    public static ItemDefinition parse(String id, ConfigNode node, GameLookup lookup, boolean withSkills) {
        if (!node.isMap()) {
            node.error("an item needs options under it, like 'item: diamond_sword'");
            return null;
        }
        if (BuiltInRegistries.ITEM.containsKey(ResourceLocation.withDefaultNamespace(id))) {
            node.error("there is already a normal item called '" + id + "'. Give yours another id");
            return null;
        }
        if (node.requiredText("item") == null) return null;
        ItemStack stack = lookup.normalItem(node.get("item"));
        if (stack == null) return null;

        String name = node.text("name", null);
        if (name != null) stack.set(DataComponents.ITEM_NAME, TextColors.parse(name));
        List<Component> lore = new ArrayList<>();
        for (ConfigNode line : node.items("lore")) {
            String text = line.asText();
            // Without this the game makes it purple and slanted.
            if (text != null) lore.add(Component.empty().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)).append(TextColors.parse(text)));
        }
        if (lore.size() > ItemLore.MAX_LINES) node.get("lore").error("an item can have at most " + ItemLore.MAX_LINES + " lines");
        else if (!lore.isEmpty()) stack.set(DataComponents.LORE, new ItemLore(lore));

        if (node.bool("unbreakable", false)) stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        if (node.has("durability")) {
            stack.set(DataComponents.MAX_STACK_SIZE, 1); // things that wear out can't be stacked
            stack.set(DataComponents.MAX_DAMAGE, node.integer("durability", 1, 1, 1000000));
            stack.set(DataComponents.DAMAGE, 0);
        }
        if (node.has("glow")) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, node.bool("glow", true));
        if (node.bool("fire-proof", false)) stack.set(DataComponents.FIRE_RESISTANT, Unit.INSTANCE);
        if (node.has("model-data")) stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(node.integer("model-data", 0, 0, 16777216)));
        String rarity = node.text("rarity", null);
        if (rarity != null) {
            List<String> names = Arrays.stream(Rarity.values()).map(each -> each.name().toLowerCase(Locale.ROOT)).toList();
            if (names.contains(rarity)) stack.set(DataComponents.RARITY, Rarity.values()[names.indexOf(rarity)]);
            else node.get("rarity").error("rarity must be one of " + String.join(", ", names) + "." + Suggest.closest(rarity, names));
        }
        String color = node.text("color", null);
        if (color != null) {
            if (color.matches("#[0-9a-fA-F]{6}")) stack.set(DataComponents.DYED_COLOR, new DyedItemColor(Integer.parseInt(color.substring(1), 16), false));
            else node.get("color").error("a color is written like \"#ff8800\", with the quotes");
        }
        readEnchantments(node, stack, lookup);
        EquipmentSlot slot = slotOf(stack);
        ItemStats.read(node, id, stack, slot, lookup);
        List<Skill> skills = withSkills ? Skill.parseForItem(id, node, lookup) : List.of();
        readFood(node, stack);

        // Not from the list of skills, because that's empty at the first look.
        boolean usable = node.items("skills").stream().anyMatch(skill -> skill.get("when") != null && skill.get("when").isValue()
                && Trigger.USE.id().equals(skill.get("when").asText()));
        if (usable && node.has("food")) node.get("food").error("an item can't have food and 'when: use'. Use 'when: consume' to do something when it's eaten");
        boolean edible = stack.getUseAnimation() == UseAnim.EAT || stack.getUseAnimation() == UseAnim.DRINK;
        if (!edible && skills.stream().anyMatch(skill -> skill.trigger() == Trigger.CONSUME)) {
            node.get("skills").warn("'when: consume' never happens, because you can't eat or drink this. Add something like 'food: 4'");
        }
        stack.set(ModComponents.ITEM.get(), new CustomItems.Tag(id, node.fingerprint(), usable));
        if (withSkills) node.finish();
        return new ItemDefinition(id, node.file(), stack, slot, skills);
    }

    private static void readEnchantments(ConfigNode node, ItemStack stack, GameLookup lookup) {
        ConfigNode enchantments = node.get("enchantments");
        if (enchantments == null) return;
        if (!enchantments.isMap()) {
            enchantments.error("enchantments are written like { sharpness: 3, looting: 1 }");
            return;
        }
        ItemEnchantments.Mutable all = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (String key : enchantments.keys()) {
            int level = enchantments.integer(key, 1, 1, 255);
            Holder<Enchantment> enchantment = lookup.findIn(enchantments.get(key), key, Registries.ENCHANTMENT, "enchantment");
            if (enchantment != null) all.set(enchantment, level);
        }
        stack.set(stack.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS, all.toImmutable());
    }

    private static void readFood(ConfigNode node, ItemStack stack) {
        if (!node.has("food")) return;
        ConfigNode food = node.get("food").asOptions("hunger");
        int hunger = (int) food.requiredNumber("hunger", 0, 20);
        stack.set(DataComponents.FOOD, new FoodProperties(hunger, (float) food.number("saturation", hunger * 1.2, 0, 40),
                food.bool("always", true), (float) food.number("seconds", 1.6, 0.05, 60), Optional.empty(), List.of()));
        food.finish();
    }

    private static EquipmentSlot slotOf(ItemStack stack) {
        EquipmentSlot special = stack.getEquipmentSlot();
        if (special != null) return special;
        Equipable wearable = Equipable.get(stack);
        return wearable == null ? EquipmentSlot.MAINHAND : wearable.getEquipmentSlot();
    }
}
