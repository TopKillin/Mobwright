package com.example.mobwright.mob;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.drop.DropTable;
import com.example.mobwright.drop.Rewards;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.stealth.Senses;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One mob from the files, checked and ready to use.
 *
 * @param file            the file it was written in
 * @param attributes      health, damage, speed and so on
 * @param equipment       null means "whatever this mob normally wears"
 * @param model           its Blockbench model, or {@link ModelLook#NONE} to look like the base mob
 * @param drops           null means the file has no drops list
 * @param rewards         who gets the drops
 * @param keepNormalDrops whether the base mob's usual loot drops as well
 * @param xp              null means "whatever this mob normally gives"
 * @param bossBar         null means no bar at the top of the screen
 * @param faction         whose side it's on, or null
 * @param rank            its rank in its faction, 1 (a foot soldier) to 5 (the leader). Mods like Worldwright use it
 */
public record MobDefinition(String id, String file, EntityType<?> base, @Nullable Component name, boolean showName,
                            Map<Holder<Attribute>, Double> attributes,
                            @Nullable Map<EquipmentSlot, ItemStack> equipment, float equipmentDropChance,
                            ModelLook model, boolean despawn, boolean silent, boolean glowing, boolean baby,
                            boolean fireProof, List<Skill> skills, @Nullable DropTable drops, Rewards rewards,
                            boolean keepNormalDrops, @Nullable Range xp, @Nullable BossBar bossBar,
                            @Nullable String faction, int rank, MobAi ai, MobLevels levels, Packs packs,
                            @Nullable Senses senses) {

    /** Names used in the files for the common attributes. */
    static final Map<String, Holder<Attribute>> STATS = new LinkedHashMap<>();

    static {
        STATS.put("health", Attributes.MAX_HEALTH);
        STATS.put("damage", Attributes.ATTACK_DAMAGE);
        STATS.put("armor", Attributes.ARMOR);
        STATS.put("speed", Attributes.MOVEMENT_SPEED);
        STATS.put("knockback-resistance", Attributes.KNOCKBACK_RESISTANCE);
        STATS.put("follow-range", Attributes.FOLLOW_RANGE);
        STATS.put("scale", Attributes.SCALE);
    }

    private static final Map<String, EquipmentSlot> SLOTS = new LinkedHashMap<>();

    static {
        SLOTS.put("hand", EquipmentSlot.MAINHAND);
        SLOTS.put("offhand", EquipmentSlot.OFFHAND);
        SLOTS.put("head", EquipmentSlot.HEAD);
        SLOTS.put("chest", EquipmentSlot.CHEST);
        SLOTS.put("legs", EquipmentSlot.LEGS);
        SLOTS.put("feet", EquipmentSlot.FEET);
    }

    /** Reads one mob. Problems are noted on the node, and then the result must not be used. */
    @Nullable
    public static MobDefinition parse(String id, ConfigNode node, GameLookup lookup) {
        if (!node.isMap()) {
            node.error("a mob needs options under it, like 'base: zombie'");
            return null;
        }
        EntityType<?> base = null;
        if (node.requiredText("base") != null) {
            Holder<EntityType<?>> found = lookup.find(node.get("base"), BuiltInRegistries.ENTITY_TYPE, "mob");
            if (found != null) base = found.value();
            if (base != null && (!DefaultAttributes.hasSupplier(base) || base == EntityType.PLAYER || base == EntityType.ARMOR_STAND)) {
                node.get("base").error("'" + node.text("base", "") + "' isn't a mob");
                base = null;
            }
        }

        String name = node.text("name", null);
        ModelLook model = ModelLook.parse(node, lookup);

        MobAi ai = MobAi.parse(node, lookup);
        Map<Holder<Attribute>, Double> attributes = new LinkedHashMap<>();
        for (Map.Entry<String, Holder<Attribute>> stat : STATS.entrySet()) {
            // With goals of its own, even a cow can attack.
            boolean harmless = base != null && !supplier(base).hasAttribute(stat.getValue());
            if (stat.getKey().equals("damage") && ai.replacesGoals() && harmless) continue;
            readAttribute(node, stat.getKey(), stat.getValue(), base, attributes);
        }
        ConfigNode more = node.get("attributes");
        if (more != null) {
            for (String key : more.keys()) {
                Holder<Attribute> attribute = attributeNamed(key);
                if (attribute == null) more.get(key).error("there is no attribute called '" + key + "'");
                else readAttribute(more, key, attribute, base, attributes);
            }
            if (!more.isMap()) more.error("attributes are written like { generic.jump_strength: 0.8 }");
        }

        Map<EquipmentSlot, ItemStack> equipment = readEquipment(node, lookup);

        List<Skill> skills = Skill.parseForMob(node, lookup);

        DropTable drops = node.has("drops") ? DropTable.parse(node.get("drops"), lookup) : null;

        MobDefinition definition = new MobDefinition(id, node.file(), base,
                name == null ? null : TextColors.parse(name), node.bool("show-name", true),
                attributes, equipment, (float) node.chance("equipment-drop-chance", 0), model,
                node.bool("despawn", true), node.bool("silent", false), node.bool("glowing", false),
                node.bool("baby", false), node.bool("fire-proof", false), skills, drops, Rewards.parse(node),
                // Listing your own drops replaces the normal ones, unless you ask for both.
                node.bool("keep-normal-drops", drops == null),
                node.has("xp") ? node.range("xp", 0, 0, 100000) : null, BossBar.parse(node),
                lookup.faction(node), node.integer("rank", 1, 1, 5), ai, MobLevels.parse(node, name), Packs.parse(node, lookup),
                Senses.parse(node));
        node.finish();
        return base == null ? null : definition;
    }

    /** Reads {@code equipment: { hand: iron_axe }}. Null if it isn't there. */
    @Nullable
    public static Map<EquipmentSlot, ItemStack> readEquipment(ConfigNode node, GameLookup lookup) {
        ConfigNode gear = node.get("equipment");
        if (gear == null) return null;
        Map<EquipmentSlot, ItemStack> equipment = readGear(gear, lookup);
        gear.finish();
        return equipment;
    }

    /** Reads {@code { hand: iron_axe, head: iron_helmet }}. */
    public static Map<EquipmentSlot, ItemStack> readGear(ConfigNode gear, GameLookup lookup) {
        Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
        if (!gear.isMap()) gear.error("equipment is written like { hand: iron_axe, head: iron_helmet }");
        for (Map.Entry<String, EquipmentSlot> slot : SLOTS.entrySet()) {
            ConfigNode item = gear.get(slot.getKey());
            ItemStack stack = item == null ? null : lookup.item(item);
            if (stack != null) equipment.put(slot.getValue(), stack);
        }
        return equipment;
    }

    /** Reads {@code { speed: 0.3, damage: 10 }} for the "stats" action. */
    public static Map<Holder<Attribute>, Double> readStats(ConfigNode node) {
        Map<Holder<Attribute>, Double> stats = new LinkedHashMap<>();
        STATS.forEach((name, attribute) -> readAttribute(node, name, attribute, null, stats));
        return stats;
    }

    @SuppressWarnings("unchecked")
    private static AttributeSupplier supplier(EntityType<?> base) {
        return DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) base);
    }

    /** What the base mob has if the file doesn't say anything, for the editor. Empty if it has no such thing. */
    public static String normalText(EntityType<?> base, String stat) {
        Holder<Attribute> attribute = STATS.get(stat);
        if (!DefaultAttributes.hasSupplier(base) || !supplier(base).hasAttribute(attribute)) return "";
        return new DecimalFormat("0.###", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(supplier(base).getBaseValue(attribute));
    }

    static double normalValue(EntityType<?> base, Holder<Attribute> attribute) {
        return supplier(base).hasAttribute(attribute) ? supplier(base).getBaseValue(attribute) : attribute.value().getDefaultValue();
    }

    @Nullable
    private static Holder<Attribute> attributeNamed(String name) {
        return BuiltInRegistries.ATTRIBUTE.holders()
                .filter(holder -> holder.key().location().toString().equals(name) || holder.key().location().getPath().equals(name))
                .findFirst().orElse(null);
    }

    private static void readAttribute(ConfigNode node, String key, Holder<Attribute> attribute,
                                      @Nullable EntityType<?> base, Map<Holder<Attribute>, Double> into) {
        if (!node.has(key)) return;
        double min = -1e9;
        double max = 1e9;
        if (attribute.value() instanceof RangedAttribute ranged) {
            min = ranged.getMinValue();
            max = ranged.getMaxValue();
        }
        // A max health of 0 would kill the mob as it spawns.
        if (attribute == Attributes.MAX_HEALTH) min = 1;
        double value = node.requiredNumber(key, min, max);
        if (base != null) {
            if (!supplier(base).hasAttribute(attribute)) {
                node.get(key).warn("'" + key + "' does nothing, because a " + EntityType.getKey(base).getPath()
                        + (attribute == Attributes.ATTACK_DAMAGE ? " doesn't attack" : " doesn't have it"));
                return;
            }
        }
        into.put(attribute, value);
    }
}
