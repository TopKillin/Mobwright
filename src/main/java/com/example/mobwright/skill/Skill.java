package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A skill: WHEN something happens, IF the conditions are true, DO the steps to the target.
 *
 * @param key      tells the skills of one mob apart, also after a restart
 * @param trigger  null for a skill from the skills folder. Those only happen when another skill uses them
 * @param every    ticks between timer skills (only used by TIMER)
 * @param signal   the signal it waits for (only used by SIGNAL)
 * @param once     it happens only once in the mob's life
 * @param target   who the steps affect unless a step says otherwise. Null if every step chooses for itself
 * @param cooldown ticks before this mob can use the skill again
 */
public record Skill(String key, @Nullable Trigger trigger, int every, @Nullable String signal, boolean once,
                    List<Condition> conditions, @Nullable Targeter target, int cooldown, List<Step> steps) {

    /**
     * One line under {@code do:}.
     *
     * @param action null for a pure wait
     * @param target overrides the skill's target when set
     * @param pause  ticks to pause before the next step
     */
    public record Step(@Nullable Action action, @Nullable Targeter target, int pause) {}

    /** A skill from the skills folder, for any mob to use, and the file it came from. */
    public record Shared(String file, Skill skill) {}

    /** Reads an entry in a file in the skills folder. It's the same as in a mob, but without "when". */
    @Nullable
    public static Shared parseShared(String id, ConfigNode node, GameLookup lookup) {
        if (!node.isMap()) {
            node.error("a skill needs options under it, at least 'do:'");
            return null;
        }
        if (node.has("when")) node.get("when").error("skills in this folder have no 'when'. Put that in the mob, with 'do: [ skill: " + id + " ]'");
        return new Shared(node.file(), parseRest("shared/" + id, node, lookup, null, 0, null, true));
    }

    /** Reads the {@code skills} list of a mob. */
    public static List<Skill> parseForMob(ConfigNode mob, GameLookup lookup) { return parseAll(mob, lookup, "", Trigger.FOR_MOBS); }

    /** Reads the {@code skills} list of an NPC. */
    public static List<Skill> parseForNpc(ConfigNode npc, GameLookup lookup) { return parseAll(npc, lookup, "", Trigger.FOR_NPCS); }

    /** Reads one skill of an item from the Itemwright mod. */
    @Nullable
    public static Skill parseForItem(String item, int number, ConfigNode skill, GameLookup lookup) {
        if (skill.has("once")) skill.get("once").error("'once' only works for mobs. Use a cooldown instead");
        return parse("item/" + item + "/", number, skill, lookup, Trigger.FOR_ITEMS);
    }

    private static List<Skill> parseAll(ConfigNode owner, GameLookup lookup, String keyStart, List<Trigger> allowed) {
        List<Skill> skills = new ArrayList<>();
        int number = 0;
        for (ConfigNode item : owner.items("skills")) {
            Skill skill = parse(keyStart, ++number, item, lookup, allowed);
            if (skill != null) skills.add(skill);
        }
        return List.copyOf(skills);
    }

    /** Reads one entry under {@code skills:}. Problems are noted, and then the result must not be used. */
    @Nullable
    private static Skill parse(String keyStart, int number, ConfigNode node, GameLookup lookup, List<Trigger> allowed) {
        if (!node.isMap()) {
            node.error("a skill starts with 'when:', like - when: hurt");
            return null;
        }
        Trigger trigger = null;
        String when = node.requiredText("when");
        if (when != null) {
            int index = Trigger.ids(allowed).indexOf(when);
            if (index >= 0) trigger = allowed.get(index);
            else node.error("'" + when + "' isn't something a skill can wait for. Use one of "
                    + String.join(", ", Trigger.ids(allowed)) + "." + Suggest.closest(when, Trigger.ids(allowed)));
        }

        int every = 0;
        if (trigger == Trigger.TIMER) {
            every = ticks(node.requiredNumber("every", 0.05, 86400));
        } else if (node.has("every") && trigger != null) {
            node.error("'every' only works with when: timer");
        }
        String signal = null;
        if (trigger == Trigger.SIGNAL) signal = node.requiredText("signal");
        else if (node.has("signal") && trigger != null) node.error("'signal' only works with when: signal");

        Skill skill = parseRest(keyStart + when + "#" + number, node, lookup, trigger, every, signal, false);
        return trigger == null ? null : skill;
    }

    private static Skill parseRest(String key, ConfigNode node, GameLookup lookup, @Nullable Trigger trigger, int every,
                                   @Nullable String signal, boolean shared) {
        List<Condition> conditions = Condition.parseAll(node.get("if"), lookup);
        ConfigNode targetNode = node.get("target");
        // Food is always for whoever eats it.
        boolean forEater = targetNode == null && trigger == Trigger.CONSUME;
        Targeter target = forEater ? Targeter.SELF : targetNode == null ? null : Targeter.parse(targetNode);
        // While the button is held down, the game clicks five times a second.
        int cooldown = ticks(node.number("cooldown", trigger == Trigger.USE ? 0.5 : 0, 0, 86400));

        // A shared skill without a target gets the one of the skill that uses it.
        List<Step> steps = Actions.parseSteps(node, "do", lookup, shared || target != null || targetNode != null);
        if (node.items("do").isEmpty()) node.error("this skill does nothing. Add actions under 'do:'");
        boolean once = node.bool("once", false);
        node.finish();
        return new Skill(key, trigger, every, signal, once, conditions, target, cooldown, steps);
    }

    /** Seconds to game ticks (20 per second). Anything above zero is at least one tick. */
    static int ticks(double seconds) {
        return seconds <= 0 ? 0 : Math.max(1, (int) Math.round(seconds * 20));
    }
}
