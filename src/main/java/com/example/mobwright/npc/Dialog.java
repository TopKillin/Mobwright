package com.example.mobwright.npc;

import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Needs;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.skill.Actions;
import com.example.mobwright.skill.Skill;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What an NPC says: pages with answers that lead to other pages. A talk begins at the page called "start". */
public record Dialog(Map<String, Page> pages) {
    public static final String START = "start";
    /** More than this doesn't fit on a small screen. */
    public static final int MAX_ANSWERS = 8;

    /** A page without answers just gets a button to end the talk. */
    public record Page(String text, List<Answer> answers) {}

    /**
     * @param goTo  the next page, or null to end the talk
     * @param steps things that happen when it's chosen, the same ones that mob skills can do
     * @param minReputation only players with at least this much reputation with the NPC's faction see it
     * @param maxReputation and at most this much
     * @param needs which players see it, by class and job
     */
    public record Answer(String text, @Nullable String goTo, List<Skill.Step> steps, int minReputation, int maxReputation, Needs needs) {}

    public Page start() { return pages.get(START); }

    /** Reads {@code dialog:}. It can be one line of text, or pages. Problems are noted. */
    @Nullable
    static Dialog parse(@Nullable ConfigNode node, GameLookup lookup) {
        if (node == null) return null;
        if (!node.isMap()) {
            String text = node.asText();
            Placeholders.check(node);
            return text == null ? null : new Dialog(Map.of(START, new Page(text, List.of())));
        }
        if (!node.has(START)) {
            node.error("a dialog needs a page called 'start'");
            return null;
        }
        Map<String, Page> pages = new LinkedHashMap<>();
        for (String name : node.keys()) {
            if (!name.matches("[a-z0-9_-]+")) node.get(name).error("page names can only use small letters, numbers, _ and -");
            pages.put(name, parsePage(node.get(name), node.keys(), lookup));
        }
        Set<String> reachable = new HashSet<>();
        follow(START, pages, reachable);
        for (String name : node.keys()) {
            if (!reachable.contains(name)) node.get(name).warn("no answer leads to this page");
        }
        return new Dialog(pages);
    }

    private static void follow(String name, Map<String, Page> pages, Set<String> seen) {
        if (!pages.containsKey(name) || !seen.add(name)) return;
        for (Answer answer : pages.get(name).answers()) {
            if (answer.goTo() != null) follow(answer.goTo(), pages, seen);
        }
    }

    private static Page parsePage(ConfigNode node, List<String> pageNames, GameLookup lookup) {
        ConfigNode options = node.asOptions("text");
        String text = options.requiredText("text");
        Placeholders.check(options.get("text"));
        if (text != null && text.isEmpty()) options.get("text").error("this page is empty. What should the NPC say?");
        List<Answer> answers = new ArrayList<>();
        for (ConfigNode item : options.items("answers")) {
            ConfigNode answer = item.asOptions("text");
            String says = answer.requiredText("text");
            Placeholders.check(answer.get("text"));
            if (says != null && says.isEmpty()) answer.get("text").error("this answer has no text");
            String goTo = answer.text("go-to", null);
            if (goTo != null && !pageNames.contains(goTo)) {
                answer.get("go-to").error("there is no page called '" + goTo + "'." + Suggest.closest(goTo, pageNames));
            }
            answers.add(new Answer(says == null ? "" : says, goTo, Actions.parseSteps(answer, "do", lookup, true),
                    answer.integer("min-reputation", Faction.MIN, Faction.MIN, Faction.MAX),
                    answer.integer("max-reputation", Faction.MAX, Faction.MIN, Faction.MAX), Needs.parse(answer)));
            answer.finish();
        }
        if (answers.size() > MAX_ANSWERS) node.error("a page can have at most " + MAX_ANSWERS + " answers");
        options.finish();
        return new Page(text == null ? "" : text, List.copyOf(answers));
    }
}
