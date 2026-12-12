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
 * @param every    ticks between timer skills (only used by TIMER)
 * @param target   who the steps affect unless a step says otherwise. Null if every step chooses for itself
 * @param cooldown ticks before this mob can use the skill again
 */
public record Skill(Trigger trigger, int every, List<Condition> conditions, @Nullable Targeter target,
                    int cooldown, List<Step> steps) {

    /**
     * One line under {@code do:}.
     *
     * @param action null for a pure wait
     * @param target overrides the skill's target when set
     * @param pause  ticks to pause before the next step
     */
    public record Step(@Nullable Action action, @Nullable Targeter target, int pause) {}

    /** Reads one entry under {@code skills:}. Problems are noted, and then the result must not be used. */
    @Nullable
    public static Skill parse(ConfigNode node, GameLookup lookup) {
        if (!node.isMap()) {
            node.error("a skill starts with 'when:', like - when: hurt");
            return null;
        }
        Trigger trigger = null;
        String when = node.requiredText("when");
        if (when != null) {
            int index = Trigger.ids().indexOf(when);
            if (index >= 0) trigger = Trigger.values()[index];
            else node.error("'" + when + "' isn't something a skill can wait for. Use one of "
                    + String.join(", ", Trigger.ids()) + "." + Suggest.closest(when, Trigger.ids()));
        }

        int every = 0;
        if (trigger == Trigger.TIMER) {
            every = ticks(node.requiredNumber("every", 0.05, 86400));
        } else if (node.has("every") && trigger != null) {
            node.error("'every' only works with when: timer");
        }

        List<Condition> conditions = Condition.parseAll(node.get("if"));
        ConfigNode targetNode = node.get("target");
        Targeter target = targetNode == null ? null : Targeter.parse(targetNode);
        int cooldown = ticks(node.number("cooldown", 0, 0, 86400));

        List<Step> steps = new ArrayList<>();
        List<ConfigNode> items = node.items("do");
        for (ConfigNode item : items) {
            Step step = Actions.parseStep(item, lookup, targetNode != null);
            if (step != null) steps.add(step);
        }
        if (items.isEmpty()) node.error("this skill does nothing. Add actions under 'do:'");
        node.finish();
        return trigger == null ? null : new Skill(trigger, every, conditions, target, cooldown, List.copyOf(steps));
    }

    /** Seconds to game ticks (20 per second). Anything above zero is at least one tick. */
    static int ticks(double seconds) {
        return seconds <= 0 ? 0 : Math.max(1, (int) Math.round(seconds * 20));
    }
}
