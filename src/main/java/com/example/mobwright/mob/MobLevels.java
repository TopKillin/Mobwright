package com.example.mobwright.mob;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Range;
import com.example.mobwright.config.TextColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * How strong a mob gets: its level, what each level adds, and what each extra player nearby adds when it spawns.
 *
 * @param start       the level it normally starts with, before what the world adds
 * @param max         it never gets higher than this
 * @param perLevel    added to a stat for each level above 1
 * @param xp          added to the XP for each level above 1, or null
 * @param drops       how much more of its own drops for each level above 1, as a fraction (0.1 is 10% more)
 * @param perDistance one level more for every this many blocks from the world's spawn point. 0 for none
 * @param perDepth    one level more for every this many blocks below sea level. 0 for none
 * @param perDays     one level more for every this many days. 0 for none
 * @param perStep     levels more for each step of difficulty above Easy
 * @param perPlayer   added to a stat for each player more than one nearby when it spawns
 * @param playerRange how near those players have to be
 * @param name        its name if that shows the level, like "&7[{level}] Goblin". Null otherwise
 */
public record MobLevels(Range start, int max, Map<Holder<Attribute>, Bonus> perLevel, @Nullable Bonus xp, double drops,
                        double perDistance, double perDepth, double perDays, int perStep,
                        Map<Holder<Attribute>, Bonus> perPlayer, double playerRange, @Nullable String name) {

    /** 10 or 10%: a number to add, or a part of the normal value. */
    public record Bonus(double number, boolean percent) {
        double of(double normal, int times) { return (percent ? normal * number / 100 : number) * times; }
    }

    public static final MobLevels NONE = new MobLevels(new Range(1, 1), 1, Map.of(), null, 0, 0, 0, 0, 0, Map.of(), 32, null);

    /** Picks the level for a new mob. {@code instead} is what a spawner or spawn rule wants, or null. */
    public int roll(ServerLevel level, BlockPos pos, @Nullable Range instead) {
        int result = (instead != null ? instead : start).roll(level.random);
        if (perDistance > 0) {
            double distance = Math.sqrt(level.getSharedSpawnPos().distSqr(pos.atY(level.getSharedSpawnPos().getY())));
            result += (int) (distance / perDistance);
        }
        if (perDepth > 0) result += (int) (Math.max(0, level.getSeaLevel() - pos.getY()) / perDepth);
        if (perDays > 0) result += (int) (level.getDayTime() / 24000 / perDays);
        result += perStep * Math.max(0, level.getDifficulty().getId() - 1);
        return Mth.clamp(result, 1, max);
    }

    /** How many players more than one are near a mob that's about to spawn here. */
    public int extraPlayers(ServerLevel level, BlockPos pos) {
        if (perPlayer.isEmpty()) return 0;
        long near = level.players().stream().filter(player -> !player.isSpectator() && player.isAlive()
                && player.distanceToSqr(pos.getCenter()) <= playerRange * playerRange).count();
        return (int) Math.max(0, near - 1);
    }

    /** Every stat this changes. */
    public Set<Holder<Attribute>> stats() {
        Set<Holder<Attribute>> stats = new LinkedHashSet<>(perLevel.keySet());
        stats.addAll(perPlayer.keySet());
        return stats;
    }

    /** A stat for a mob of this level, starting from what it would have at level 1. */
    public double stat(Holder<Attribute> attribute, double normal, int level, int players) {
        double value = normal;
        Bonus each = perLevel.get(attribute);
        if (each != null) value += each.of(normal, level - 1);
        Bonus perOne = perPlayer.get(attribute);
        if (perOne != null) value += perOne.of(normal, players);
        if (attribute == Attributes.MAX_HEALTH) value = Math.max(1, value);
        return attribute.value().sanitizeValue(value);
    }

    public int xp(int normal, int level) {
        return xp == null ? normal : Math.max(0, (int) Math.round(normal + xp.of(normal, level - 1)));
    }

    /** Its name for this level, or null if the name doesn't show the level. */
    @Nullable
    public Component nameFor(int level) { return name == null ? null : TextColors.parse(name.replace("{level}", String.valueOf(level))); }

    // ------------------------------------------------------------------ reading

    /** @param name the mob's name as the file writes it, already read */
    public static MobLevels parse(ConfigNode mob, @Nullable String name) {
        boolean named = name != null && name.contains("{level}");
        if (!mob.has("level") && !mob.has("per-level") && !mob.has("level-from") && !mob.has("per-player") && !named) return NONE;
        int max = mob.integer("max-level", 100, 1, 1000);
        Range start = mob.range("level", 1, 1, 1000);
        if (start.max() > max) mob.get("level").error("the level is above max-level (" + max + ")");

        Map<Holder<Attribute>, Bonus> perLevel = new LinkedHashMap<>();
        Bonus xp = null;
        double drops = 0;
        ConfigNode each = mob.get("per-level");
        if (each != null) {
            if (!each.isMap()) each.error("write what each level adds, like { health: 10%, damage: 1 }");
            readBonuses(each, perLevel);
            if (each.has("xp")) xp = bonus(each, "xp");
            if (each.has("drops")) {
                ConfigNode.Amount amount = each.amount("drops");
                if (amount != null && !amount.percent()) each.get("drops").error("drops are written as a percentage, like 10%");
                else if (amount != null) drops = Math.max(0, amount.number() / 100);
            }
            each.finish();
        }

        double perDistance = 0;
        double perDepth = 0;
        double perDays = 0;
        int perStep = 0;
        ConfigNode from = mob.get("level-from");
        if (from != null) {
            if (!from.isMap()) from.error("write what raises the level, like { distance: 300, depth: 20 }");
            perDistance = from.number("distance", 0, 1, 1000000);
            perDepth = from.number("depth", 0, 1, 1000);
            perDays = from.number("days", 0, 0.01, 1000000);
            perStep = from.integer("difficulty", 0, 0, 100);
            from.finish();
        }

        Map<Holder<Attribute>, Bonus> perPlayer = new LinkedHashMap<>();
        double range = 32;
        ConfigNode players = mob.get("per-player");
        if (players != null) {
            if (!players.isMap()) players.error("write what each extra player adds, like { health: 50% }");
            readBonuses(players, perPlayer);
            range = players.number("range", 32, 1, 256);
            players.finish();
        }
        return new MobLevels(start, max, Map.copyOf(perLevel), xp, drops, perDistance, perDepth, perDays, perStep,
                Map.copyOf(perPlayer), range, named ? name : null);
    }

    private static void readBonuses(ConfigNode node, Map<Holder<Attribute>, Bonus> into) {
        MobDefinition.STATS.forEach((key, attribute) -> {
            Bonus bonus = node.has(key) ? bonus(node, key) : null;
            if (bonus != null) into.put(attribute, bonus);
        });
    }

    @Nullable
    private static Bonus bonus(ConfigNode node, String key) {
        ConfigNode.Amount amount = node.amount(key);
        return amount == null ? null : new Bonus(amount.number(), amount.percent());
    }
}
