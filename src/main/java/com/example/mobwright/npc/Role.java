package com.example.mobwright.npc;

import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Needs;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.work.Job;
import net.minecraft.world.item.ItemStack;

import java.util.Set;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** An NPC's job. */
public sealed interface Role {
    List<String> TYPES = List.of("trader", "guard", "follower", "worker");
    int TICKS_PER_MINUTE = 20 * 60;

    /**
     * @param restockTicks   how long after the first sale everything is back in stock
     * @param friendDiscount what friends of its faction pay less, from 0 to 1
     * @param answer         what the player says to see the goods, if it also has a dialog
     * @param needs          who it sells to, by class and job
     */
    record Trader(List<Trade> trades, int restockTicks, double friendDiscount, String answer, Needs needs) implements Role {}

    /**
     * @param key        tells trades apart when remembering what was sold
     * @param price      one or two stacks
     * @param stock      how many times it can be bought before it runs out
     * @param reputation only players with at least this much see it
     * @param needs      and only these, by class and job
     */
    record Trade(String key, ItemStack item, List<ItemStack> price, int stock, int reputation, Needs needs) {}

    /**
     * @param range    how far from its place it protects
     * @param monsters also fights ordinary monsters, not just enemies of its faction
     * @param ignores  monsters it leaves alone, by custom or normal id
     */
    record Guard(double damage, int range, boolean monsters, Set<String> ignores) implements Role {}

    /**
     * @param price  null if it comes along for free
     * @param ticks  how long it stays. 0 is forever
     * @param fights helps its boss in a fight
     * @param answer what the player says to hire it
     * @param needs  who can hire it, by class and job
     */
    record Follower(@Nullable ItemStack price, int ticks, boolean fights, double damage, String answer, Needs needs) implements Role {}

    /**
     * @param jobs    the most important one first
     * @param range   how far from its place it works
     * @param night   true if it only works at night, false if only by day. Null if always
     * @param storage the name of the chests it uses, or empty for any
     * @param speed   2 is twice as fast
     * @param answer  what the player says to hear what it's doing
     */
    record Worker(List<Job> jobs, int range, @Nullable Boolean night, String storage, double speed, String answer) implements Role {}

    /** Reads {@code role:}. Problems are noted. */
    @Nullable
    static Role parse(@Nullable ConfigNode node, GameLookup lookup) {
        if (node == null) return null;
        ConfigNode options = node.asOptions("type");
        String type = options.requiredText("type");
        if (type == null) return null;
        Placeholders.check(options.get("answer"));
        Role role = switch (type) {
            case "trader" -> {
                List<Trade> trades = new ArrayList<>();
                for (ConfigNode item : options.items("trades")) {
                    Trade trade = parseTrade(item, lookup);
                    if (trade != null) trades.add(trade);
                }
                if (!options.has("trades")) options.warn("this trader has no trades yet");
                yield new Trader(List.copyOf(trades), minutes(options, "restock", 20), options.chance("friend-discount", 0),
                        options.text("answer", "What do you sell?"), Needs.parse(options));
            }
            case "guard" -> new Guard(options.number("damage", 3, 0, 1000), options.integer("range", 16, 2, 48),
                    options.bool("monsters", true), lookup.mobIds(options, "ignores"));
            case "follower" -> new Follower(options.has("price") ? lookup.amountOfItem(options.get("price")) : null,
                    minutes(options, "time", 20), options.bool("fights", true), options.number("damage", 3, 0, 1000),
                    options.text("answer", "Come with me"), Needs.parse(options));
            case "worker" -> new Worker(Job.parseAll(options, lookup), options.integer("range", 16, 2, 32), night(options), options.text("storage", ""),
                    options.number("speed", 1, 0.1, 20), options.text("answer", "How is the work going?"));
            default -> {
                options.error("there is no role called '" + type + "'." + Suggest.closest(type, TYPES) + " Available: " + String.join(", ", TYPES));
                yield null;
            }
        };
        if (role != null) options.finish();
        return role;
    }

    @Nullable
    private static Boolean night(ConfigNode options) {
        String time = options.text("time", "always");
        if (time.equals("day") || time.equals("night")) return time.equals("night");
        if (!time.equals("always")) options.get("time").error("the time must be day, night or always");
        return null;
    }

    private static int minutes(ConfigNode options, String key, int normally) {
        return (int) (options.number(key, normally, 0, 100000) * TICKS_PER_MINUTE);
    }

    @Nullable
    private static Trade parseTrade(ConfigNode node, GameLookup lookup) {
        if (!node.isMap()) {
            node.error("a trade is written like { item: 3 bread, price: 1 emerald }");
            return null;
        }
        ItemStack item = node.requiredText("item") == null ? null : lookup.amountOfItem(node.get("item"));
        List<ItemStack> price = new ArrayList<>();
        StringBuilder key = new StringBuilder(node.text("item", ""));
        for (ConfigNode each : node.items("price")) {
            ItemStack stack = lookup.amountOfItem(each);
            if (stack != null) price.add(stack);
            if (each.isValue()) key.append(" for ").append(each.asText());
        }
        if (!node.has("price")) node.error("'price' is missing");
        if (price.size() > 2) node.get("price").error("a price can have at most 2 different items");
        Trade trade = new Trade(key.toString(), item, List.copyOf(price), node.integer("stock", Integer.MAX_VALUE, 1, Integer.MAX_VALUE),
                node.integer("reputation", Faction.MIN, Faction.MIN, Faction.MAX), Needs.parse(node));
        node.finish();
        return item == null || price.isEmpty() ? null : trade;
    }
}
