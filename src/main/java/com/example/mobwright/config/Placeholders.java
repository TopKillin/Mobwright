package com.example.mobwright.config;

import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.link.MagicSpellsLink;
import com.example.mobwright.skill.Condition;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Codes in texts that turn into a value: {@code %player:health%}, {@code %caster:name%}, {@code %target:health:0%}.
 * They are the same ones as in Spellwright, and that mod fills in what's about magic.
 */
public final class Placeholders {
    /** What every player and creature has. */
    private static final Set<String> OWN = Set.of("name", "health", "max-health", "world", "x", "y", "z", "xp-level", "level", "reputation", "faction");
    /** Only Spellwright knows these. Without it they are 0. */
    private static final Set<String> MAGIC = Set.of("mana", "max-mana", "magic-level", "class", "subclass"), MAGIC_OF = Set.of("rank", "cooldown", "resource", "max-resource", "job-level");
    /** Also variables of Spellwright, like %var:souls%. */
    public static final Pattern CODE = Pattern.compile("%(?:(?<who>player|caster|target):(?<key>[\\w-]+)(?::(?<rest>[^%]+))?|(?<var>(?:var|castervar|targetvar|playervar):[^%]+))%",
            Pattern.CASE_INSENSITIVE);

    /**
     * Fills in a text that still has its {@code &} colors.
     *
     * @param player whoever reads it
     * @param caster the mob or NPC it's from
     */
    public static String fill(String text, @Nullable LivingEntity player, @Nullable LivingEntity caster, @Nullable LivingEntity target) {
        return fill(text, player, caster, target, false);
    }

    /** The same for a command. Names are then the ones that commands understand, which for a mob is a long id. */
    public static String fillCommand(String text, @Nullable LivingEntity player, @Nullable LivingEntity caster) { return fill(text, player, caster, player, true); }

    private static String fill(String text, @Nullable LivingEntity player, @Nullable LivingEntity caster, @Nullable LivingEntity target, boolean command) {
        if (text.indexOf('%') < 0) return text;
        return CODE.matcher(text).replaceAll(found -> {
            Matcher code = CODE.matcher(found.group());
            code.matches();
            if (code.group("var") != null || !OWN.contains(keyOf(code))) {
                String value = MagicSpellsLink.fill(code.group(), player, caster, target);
                // An older Spellwright leaves it as it is.
                boolean known = code.group("var") != null || MAGIC.contains(keyOf(code)) || MAGIC_OF.contains(keyOf(code));
                return Matcher.quoteReplacement(!value.equals(code.group()) ? value : known && !keyOf(code).endsWith("class") ? "0" : "");
            }
            LivingEntity who = switch (code.group("who").toLowerCase(Locale.ROOT)) {
                case "caster" -> caster;
                case "target" -> target;
                default -> player;
            };
            return Matcher.quoteReplacement(about(who, caster, keyOf(code), code.group("rest"), command));
        });
    }

    private static String about(@Nullable LivingEntity who, @Nullable LivingEntity caster, String key, @Nullable String decimals, boolean command) {
        Faction faction = key.equals("faction") ? Factions.of(who) : key.equals("reputation") ? Factions.of(caster) : null;
        return switch (key) {
            // && is a plain &, so nobody's name changes the colors.
            case "name" -> who == null ? "" : command ? who.getScoreboardName() : who.getName().getString().replace("&", "&&");
            case "world" -> who == null ? "" : who.level().dimension().location().getPath();
            case "faction" -> faction == null ? "" : faction.name().getString();
            default -> number(who == null ? 0 : switch (key) {
                case "health" -> who.getHealth();
                case "max-health" -> who.getMaxHealth();
                case "x" -> decimals == null ? who.getBlockX() : who.getX();
                case "y" -> decimals == null ? who.getBlockY() : who.getY();
                case "z" -> decimals == null ? who.getBlockZ() : who.getZ();
                case "level" -> Condition.levelOf(who);
                case "xp-level" -> who instanceof Player player ? player.experienceLevel : 0;
                case "reputation" -> who instanceof Player player && faction != null ? Factions.reputation(player, faction) : 0;
                default -> 0;
            }, decimals);
        };
    }

    private static String keyOf(Matcher code) { return code.group("key").toLowerCase(Locale.ROOT).replace('_', '-'); }

    /** Warns about mistakes in a text. The rest of it still works. */
    public static void check(@Nullable ConfigNode node) {
        if (node == null || !node.isValue()) return;
        Matcher code = CODE.matcher(node.asText());
        while (code.find()) {
            boolean variable = code.group("var") != null, magic = variable || MAGIC.contains(keyOf(code)) || MAGIC_OF.contains(keyOf(code));
            if (magic) {
                if (!MagicSpellsLink.isAvailable()) node.warn(code.group() + " needs the Spellwright mod");
                else if (!variable && MAGIC_OF.contains(keyOf(code)) && code.group("rest") == null) node.warn(code.group() + " needs a name too, like %player:" + keyOf(code) + (keyOf(code).endsWith("resource") ? ":mana%" : keyOf(code).equals("job-level") ? ":miner%" : ":fireball%"));
            } else if (!OWN.contains(keyOf(code))) {
                List<String> all = Stream.of(OWN, MAGIC, MAGIC_OF).flatMap(Set::stream).sorted().toList();
                node.warn(code.group() + " isn't something it can show. Use one of " + String.join(", ", all) + "." + Suggest.closest(keyOf(code), all));
            } else if (code.group("rest") != null && !code.group("rest").matches("\\d")) {
                node.warn("the end of " + code.group() + " has to be the number of decimals, like :0");
            }
        }
    }

    private static String number(double value, @Nullable String decimals) {
        if (decimals != null && decimals.matches("\\d")) return String.format(Locale.ROOT, "%." + decimals + "f", value);
        // 20 instead of 20.0, and 12.3 instead of 12.300000190734863
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("\\.?0+$", "");
    }

    private Placeholders() {}
}
