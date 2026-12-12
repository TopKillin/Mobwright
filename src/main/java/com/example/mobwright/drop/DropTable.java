package com.example.mobwright.drop;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Range;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.skill.Condition;
import com.example.mobwright.skill.SkillContext;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Things that can drop. Written inside a mob, or as a table in config/mobwright/drops that many mobs can use.
 *
 * @param pick null: every line gets its own roll. Otherwise: this many lines are picked, by their weight
 */
public record DropTable(String file, @Nullable Range pick, List<Drop> drops) {
    /** Tables can use other tables. One that keeps using itself has to stop somewhere. */
    private static final int MAX_NESTED = 8;

    /**
     * @param item    null if it's a table, or nothing at all
     * @param table   the id of another table, or null
     * @param looting extra chance for every level of Looting on the weapon
     */
    public record Drop(@Nullable ItemStack item, @Nullable String table, Range amount, double chance, double looting,
                       double weight, List<Condition> conditions) {}

    /** @param context who died and who did it */
    public void roll(SkillContext context, Consumer<ItemStack> result) { roll(context, lootingOf(context), result, 0); }

    private void roll(SkillContext context, int looting, Consumer<ItemStack> result, int nested) {
        RandomSource random = context.user().getRandom();
        List<Drop> possible = drops.stream().filter(drop -> drop.conditions().stream().allMatch(condition -> condition.test(context))).toList();
        if (pick == null) {
            for (Drop drop : possible) give(drop, context, looting, result, nested);
            return;
        }
        double total = possible.stream().mapToDouble(Drop::weight).sum();
        for (int left = pick.roll(random); left > 0 && !possible.isEmpty(); left--) {
            double roll = random.nextDouble() * total;
            Drop chosen = possible.getLast();
            for (Drop drop : possible) {
                roll -= drop.weight();
                if (roll >= 0) continue;
                chosen = drop;
                break;
            }
            give(chosen, context, looting, result, nested);
        }
    }

    private static void give(Drop drop, SkillContext context, int looting, Consumer<ItemStack> result, int nested) {
        RandomSource random = context.user().getRandom();
        if (random.nextDouble() >= drop.chance() + looting * drop.looting()) return;
        int amount = drop.amount().roll(random);
        if (drop.table() != null) {
            DropTable table = Mobs.drops().get(drop.table());
            if (table == null || nested >= MAX_NESTED) return;
            for (int i = 0; i < amount; i++) table.roll(context, looting, result, nested + 1);
        } else if (drop.item() != null) {
            while (amount > 0) {
                ItemStack stack = drop.item().copyWithCount(Math.min(amount, drop.item().getMaxStackSize()));
                amount -= stack.getCount();
                result.accept(stack);
            }
        }
    }

    private static int lootingOf(SkillContext context) {
        if (context.other() == null) return 0;
        return EnchantmentHelper.getEnchantmentLevel(context.level().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.LOOTING), context.other());
    }

    // ------------------------------------------------------------------ reading

    /** Reads a list of drops, or { pick: 1, drops: [...] }. Problems are noted. */
    public static DropTable parse(ConfigNode node, GameLookup lookup) {
        boolean withOptions = node.isMap() && (node.keys().contains("drops") || node.keys().contains("pick"));
        // A list, or just one drop without the "-".
        ConfigNode options = withOptions ? node : node.wrapped("drops");
        Range pick = options.has("pick") ? options.range("pick", 1, 0, 100) : null;
        List<Drop> drops = new ArrayList<>();
        for (ConfigNode item : options.items("drops")) {
            Drop drop = parseDrop(item.asOptions("item"), lookup, pick != null);
            if (drop != null) drops.add(drop);
        }
        if (withOptions && !options.has("drops")) options.error("'drops' is missing");
        if (withOptions) options.finish();
        return new DropTable(node.file(), pick, List.copyOf(drops));
    }

    @Nullable
    private static Drop parseDrop(ConfigNode options, GameLookup lookup, boolean picking) {
        boolean nothing = options.bool("nothing", false);
        int kinds = (options.has("item") ? 1 : 0) + (options.has("table") ? 1 : 0) + (nothing ? 1 : 0);
        if (kinds != 1) options.error("a drop needs either 'item' or 'table'");
        if (nothing && !picking) options.error("'nothing: true' only makes sense together with 'pick'");
        if (options.has("weight") && !picking) options.error("'weight' only works together with 'pick'. Use 'chance' here");
        ItemStack item = options.has("item") ? lookup.item(options.get("item")) : null;
        String table = options.text("table", null);
        if (table != null) lookup.addDropReference(options.get("table"), table);
        Drop drop = new Drop(item, table, options.range("amount", 1, 0, 1000), options.chance("chance", 1), options.chance("looting", 0),
                options.number("weight", 1, 0.001, 1000000), Condition.parseAll(options.get("if"), lookup));
        options.finish();
        return kinds == 1 ? drop : null;
    }
}
