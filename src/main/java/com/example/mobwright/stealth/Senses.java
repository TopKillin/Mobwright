package com.example.mobwright.stealth;

import com.example.mobwright.config.ConfigNode;

import javax.annotation.Nullable;

/**
 * How a mob notices players: {@code senses: true}, or with options. A mob without senses notices players the normal way.
 *
 * @param sight       how far it sees a player standing in daylight, in blocks
 * @param angle       how wide it looks, in degrees. 360 sees all around
 * @param hearing     how far it hears a normal noise, like breaking a block
 * @param notice      ticks to spot someone it sees at the edge of its sight. Closer is faster
 * @param losesSight  ticks it still knows where someone is after they got out of its sight
 * @param search      ticks it searches before it gives up
 * @param alarm       friends this close are told when it spots someone. 0 for none
 * @param sneakAttack damage times this when it's hit by someone it hasn't spotted. 1 for no extra damage
 * @param sneakShot   the same for arrows and other things that fly. Normally the same as sneakAttack
 */
public record Senses(double sight, double angle, double hearing, int notice, int losesSight, int search, double alarm, double sneakAttack, double sneakShot) {

    public static final Senses NORMAL = new Senses(16, 120, 12, 30, 60, 200, 12, 2, 2);

    /** The names in the file, for the editor. */
    public static final java.util.List<String> OPTIONS = java.util.List.of("sight", "angle", "hearing", "notice", "loses-sight", "search", "alarm", "sneak-attack", "sneak-shot");

    /** Null if the mob has no senses. */
    @Nullable
    public static Senses parse(ConfigNode mob) {
        ConfigNode node = mob.get("senses");
        if (node == null) return null;
        if (!node.isMap()) return mob.bool("senses", false) ? NORMAL : null;
        double sneakAttack = multiplier(node, "sneak-attack", NORMAL.sneakAttack());
        Senses senses = new Senses(node.number("sight", NORMAL.sight(), 1, 128), node.number("angle", NORMAL.angle(), 10, 360),
                node.number("hearing", NORMAL.hearing(), 0, 128), ticks(node.number("notice", 1.5, 0, 60)),
                ticks(node.number("loses-sight", 3, 0, 60)), ticks(node.number("search", 10, 0, 600)), node.number("alarm", NORMAL.alarm(), 0, 128),
                sneakAttack, multiplier(node, "sneak-shot", sneakAttack));
        node.finish();
        return senses;
    }

    /** 200% or 2. */
    private static double multiplier(ConfigNode node, String key, double normally) {
        ConfigNode.Amount amount = node.amount(key);
        if (amount == null) return normally;
        double times = amount.percent() ? amount.number() / 100 : amount.number();
        if (times < 1 || times > 100) {
            node.get(key).error(key + " goes from 1 (no extra damage) to 100, or from 100% to 10000%");
            return normally;
        }
        return times;
    }

    private static int ticks(double seconds) { return (int) Math.round(seconds * 20); }
}
