package com.example.mobwright.skill;

import com.example.mobwright.config.YamlText;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a skill can be made of, explained for the skill editor. Tests make sure this matches what the files accept.
 * A value is written the way it would be in the file, but without the outer { }, like {@code id: poison, seconds: 5}.
 */
public final class SkillParts {
    /**
     * One thing to choose from.
     *
     * @param value what it starts with. Empty if it needs nothing
     */
    public record Part(String text, String value) {}

    public static final Map<String, Part> WHEN = new LinkedHashMap<>();
    public static final Map<String, Part> IF = new LinkedHashMap<>();
    public static final Map<String, Part> TARGETS = new LinkedHashMap<>();
    public static final Map<String, Part> ACTIONS = new LinkedHashMap<>();

    static {
        WHEN.put("spawn", new Part("It was just created", ""));
        WHEN.put("attack", new Part("It damaged something, also with arrows", ""));
        WHEN.put("hurt", new Part("It took damage and survived", ""));
        WHEN.put("death", new Part("It died", ""));
        WHEN.put("kill", new Part("It killed something", ""));
        WHEN.put("fight", new Part("It started chasing someone", ""));
        WHEN.put("calm", new Part("It stopped chasing", ""));
        WHEN.put("alert", new Part("It spotted a player. Only for mobs with senses", ""));
        WHEN.put("interact", new Part("A player right-clicked it", ""));
        WHEN.put("signal", new Part("Another mob sent a signal with this name", "charge"));
        WHEN.put("timer", new Part("Again and again, every so many seconds", "5"));

        IF.put("chance", new Part("Only sometimes, like 30%", "30%"));
        IF.put("health-below", new Part("Its health is below this. 50% or a number", "50%"));
        IF.put("health-above", new Part("Its health is above this", "50%"));
        IF.put("target-health-below", new Part("The health of who it fights is below this", "30%"));
        IF.put("target-within", new Part("Who it fights is closer than this many blocks", "4"));
        IF.put("target-beyond", new Part("Who it fights is further away than this", "8"));
        IF.put("sees-target", new Part("Nothing is in the way. true or false", "true"));
        IF.put("fighting", new Part("It's chasing someone. true or false", "true"));
        IF.put("players-nearby", new Part("A player is within this many blocks", "10"));
        IF.put("minions-below", new Part("It has fewer living minions than this", "3"));
        IF.put("level-above", new Part("Its level is above this", "3"));
        IF.put("level-below", new Part("Its level is below this", "5"));
        IF.put("phase", new Part("It's in this phase. Or several: [angry, furious]", "angry"));
        IF.put("has-effect", new Part("It has this potion effect", "strength"));
        IF.put("on-fire", new Part("It burns. true or false", "true"));
        IF.put("in-water", new Part("It's in water. true or false", "true"));
        IF.put("raining", new Part("It rains. true or false", "true"));
        IF.put("sneaking", new Part("It sneaks. true or false", "true"));
        IF.put("spotted", new Part("A mob: it has spotted someone. A player: a mob has spotted them", "false"));
        IF.put("by-player", new Part("A player hit it, killed it, clicked it...", "true"));
        IF.put("class", new Part("The player has this Spellwright class or subclass. any is every class. Or several: [fire_mage, cleric]", "any"));
        IF.put("job-level", new Part("The player has at least this level in a Spellwright job", "miner: 10"));
        IF.put("magic-level", new Part("The player has at least this magic level in Spellwright", "5"));
        IF.put("biome", new Part("It's in this biome, or a group like \"#is_forest\"", "plains"));
        IF.put("time", new Part("day or night", "night"));
        IF.put("not", new Part("None of these is true", "phase: angry"));
        IF.put("any", new Part("At least one of these is true", "on-fire: true, raining: true"));

        TARGETS.put("self", new Part("The mob itself", ""));
        TARGETS.put("attacker", new Part("Who hurt or killed it", ""));
        TARGETS.put("target", new Part("Who it just hit, or else who it's chasing", ""));
        TARGETS.put("other", new Part("Whoever else is involved: who it killed, who clicked it...", ""));
        TARGETS.put("nearest-player", new Part("Up to 64 blocks away", ""));
        TARGETS.put("top-threat", new Part("Who did the most damage to it", ""));
        TARGETS.put("everyone-fighting", new Part("Everyone who is fighting it", ""));
        TARGETS.put("minions", new Part("Mobs it summoned", ""));
        TARGETS.put("master", new Part("The mob that summoned it", ""));
        TARGETS.put("players-within", new Part("Players up to this many blocks away", "6"));
        TARGETS.put("mobs-within", new Part("Mobs up to this many blocks away", "6"));
        TARGETS.put("all-within", new Part("Players and mobs up to this many blocks away", "6"));
        TARGETS.put("allies-within", new Part("Its friends up to this many blocks away", "8"));
        TARGETS.put("enemies-within", new Part("Its enemies up to this many blocks away", "8"));
        TARGETS.put("in-front", new Part("Everyone in front of it, up to this many blocks", "5"));
        TARGETS.put("looking-at", new Part("A place: what it looks at, up to this far", "20"));
        TARGETS.put("ahead", new Part("A place: this many blocks in front of it", "4"));
        TARGETS.put("ring", new Part("Places in a circle around it", "5, amount: 8"));
        TARGETS.put("random-spots", new Part("Places somewhere around it", "6, amount: 4"));

        ACTIONS.put("skill", new Part("Use a skill from the skills folder", ""));
        ACTIONS.put("damage", new Part("Hurts it", "5"));
        ACTIONS.put("heal", new Part("Heals it", "5"));
        ACTIONS.put("ignite", new Part("Sets it on fire, for seconds", "4"));
        ACTIONS.put("knockback", new Part("Pushes it away", "1.5"));
        ACTIONS.put("pull", new Part("Pulls it closer", "1"));
        ACTIONS.put("launch", new Part("Throws it up in the air", "0.6"));
        ACTIONS.put("effect", new Part("A potion effect", "id: slowness, seconds: 5, level: 1"));
        ACTIONS.put("remove-effect", new Part("Takes away an effect, or all", "poison"));
        ACTIONS.put("message", new Part("A chat message. {mob}, {player}, {level} and codes like %player:health% are filled in", "&cRun, {player}!"));
        ACTIONS.put("title", new Part("Big text on the screen", "text: '&cPhase two', seconds: 3"));
        ACTIONS.put("give", new Part("Gives items to players", "item: bread, amount: 1"));
        ACTIONS.put("take", new Part("Takes items from players, not in Creative", "item: stick, amount: 1"));
        ACTIONS.put("command", new Part("Runs a command. @s is the target", "say Hello"));
        ACTIONS.put("cast-spell", new Part("Casts a spell from the Spellwright mod", "fireball"));
        ACTIONS.put("reputation", new Part("Changes what its faction thinks of players", "5"));
        ACTIONS.put("threat", new Part("Makes it more of a threat to the mob", "50"));
        ACTIONS.put("aura", new Part("Repeats something for a while", "seconds: 6, every: 1, do: [damage: 1]"));
        ACTIONS.put("invulnerable", new Part("Can't be hurt for this many seconds", "3"));
        ACTIONS.put("stats", new Part("Changes stats, like in the Stats tab", "speed: 0.3, damage: 8"));
        ACTIONS.put("equip", new Part("Changes gear", "hand: iron_axe"));
        ACTIONS.put("vanish", new Part("Makes a mob disappear, without drops", "true"));
        ACTIONS.put("projectile", new Part("Shoots something: particles, a model, or an item. Works on places too",
                "particle: flame, speed: 16, range: 24, hit: [damage: 4]"));
        ACTIONS.put("leap", new Part("Jumps there. Works on places too", "1"));
        ACTIONS.put("teleport", new Part("Teleports near, behind or at it", "behind"));
        ACTIONS.put("summon", new Part("Summons mobs, yours or normal ones", "mob: zombie, amount: 2, radius: 3, max-nearby: 6"));
        ACTIONS.put("particles", new Part("Particles", "id: flame, amount: 20"));
        ACTIONS.put("show-model", new Part("Shows a Blockbench model, an item or a block for a while", "item: amethyst_shard, seconds: 3, height: 2, spin: 90, follow: true"));
        ACTIONS.put("sound", new Part("A sound", "entity.blaze.shoot"));
        ACTIONS.put("explode", new Part("An explosion. Add break-blocks: true to break blocks", "power: 2, fire: false"));
        ACTIONS.put("lightning", new Part("A lightning strike", "true"));
        ACTIONS.put("random-skill", new Part("Uses one of several skills from the skills folder", "[]"));
        ACTIONS.put("build", new Part("Asks builders for a building", "cottage"));
        ACTIONS.put("animation", new Part("Plays an animation of its Blockbench model", "attack"));
        ACTIONS.put("phase", new Part("Goes to another phase", "angry"));
        ACTIONS.put("signal", new Part("Sends a signal to mobs nearby", "charge"));
        ACTIONS.put("noise", new Part("A noise there. Mobs with senses come to look. 1 is a broken block", "1"));
        ACTIONS.put("hide", new Part("Mobs can't see or hear a player for this many seconds", "5"));
        ACTIONS.put("wait", new Part("Waits this many seconds before the next line", "1"));
    }

    /** What a new skill with this "when" is most likely about. Null for no target of its own. */
    @Nullable
    public static String usualTarget(String when) {
        return switch (when) {
            case "attack", "fight" -> "target";
            case "alert" -> "other";
            case "hurt", "death" -> "attacker";
            case "kill", "interact", "signal" -> "other";
            default -> null;
        };
    }

    /** "hurt every 5s if chance: ice_nova, sound" in one line. */
    public static String describe(Object skill) {
        Map<?, ?> map = skill instanceof Map<?, ?> found ? found : Map.of();
        StringBuilder line = new StringBuilder(text(map.get("when")));
        if (map.containsKey("every")) line.append(" every ").append(text(map.get("every"))).append("s");
        if (map.containsKey("signal")) line.append(" ").append(text(map.get("signal")));
        if (map.get("if") instanceof Map<?, ?> conditions) line.append(" if ").append(String.join(", ", conditions.keySet().stream().map(String::valueOf).toList()));
        if (!line.isEmpty()) line.append(": ");
        List<?> steps = map.get("do") instanceof List<?> list ? list : List.of();
        line.append(steps.isEmpty() ? "does nothing yet" : String.join(", ", steps.stream().map(SkillParts::describeStep).toList()));
        return line.toString();
    }

    private static String describeStep(Object step) {
        String name = actionOf(step);
        Object value = step instanceof Map<?, ?> map ? map.get(name) : null;
        if (name.equals("cast-spell")) return "cast " + text(value instanceof Map<?, ?> options ? options.get("spell") : value);
        return name.equals("skill") && value instanceof String id ? id : name;
    }

    /** The name of the action of a line under "do". */
    public static String actionOf(Object step) {
        if (!(step instanceof Map<?, ?> map)) return text(step);
        return map.keySet().stream().map(String::valueOf).filter(key -> !key.equals("target")).findFirst().orElse("");
    }

    /** The name of a target, like "players-within" for {@code { players-within: 6 }}. */
    public static String targetName(@Nullable Object target) {
        if (target instanceof Map<?, ?> map) {
            return map.keySet().stream().map(String::valueOf).filter(TARGETS::containsKey).findFirst().orElse("(see file)");
        }
        return text(target);
    }

    /** A new target with this name, with its usual distance. */
    public static Object newTarget(String name) {
        Part part = TARGETS.get(name);
        return part == null || part.value().isEmpty() ? name : YamlText.readFlow(name + ": " + part.value());
    }

    private static String text(@Nullable Object value) { return value == null ? "" : String.valueOf(value); }

    private SkillParts() {}
}
