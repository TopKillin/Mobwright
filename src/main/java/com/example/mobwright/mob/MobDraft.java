package com.example.mobwright.mob;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.editor.Draft;
import com.example.mobwright.skill.SkillParts;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A mob while it's being changed in the editor. See {@link Draft}. */
public final class MobDraft extends Draft {
    private static final List<String> ORDER = List.of("base", "name", "show-name", "model", "animations", "attach", "health", "damage", "armor",
            "speed", "knockback-resistance", "follow-range", "scale", "attributes", "equipment", "equipment-drop-chance", "baby", "glowing",
            "silent", "fire-proof", "despawn", "faction", "rank", "threat", "goals", "targets", "boss-bar", "skills", "xp", "drops", "keep-normal-drops",
            "drops-for", "min-damage-share", "show-damage", "level", "max-level", "per-level", "level-from", "per-player", "rides", "followers", "senses");

    /**
     * Explains one goal or target in the editor.
     *
     * @param option what the box next to it is for, or empty if it needs no box
     */
    public record Hint(String option, String text) {}

    public static final Map<String, Hint> GOAL_HINTS = new LinkedHashMap<>();
    public static final Map<String, Hint> TARGET_HINTS = new LinkedHashMap<>();

    static {
        GOAL_HINTS.put("base", new Hint("", "Everything the normal mob does"));
        GOAL_HINTS.put("swim", new Hint("", "Doesn't sink. Almost every mob needs it"));
        GOAL_HINTS.put("melee", new Hint("speed, normally 1", "Runs to its target and hits it"));
        GOAL_HINTS.put("shoot", new Hint("range, normally 15", "For mobs that can shoot"));
        GOAL_HINTS.put("keep-distance", new Hint("blocks, normally 8", "Backs off when its target is too close"));
        GOAL_HINTS.put("leap", new Hint("strength, normally 0.4", "Jumps at its target"));
        GOAL_HINTS.put("avoid-players", new Hint("blocks, normally 8", "Runs from players"));
        GOAL_HINTS.put("panic", new Hint("speed, normally 1.4", "Runs around when it's hurt"));
        GOAL_HINTS.put("follow-master", new Hint("blocks, normally 6", "Stays near whoever summoned it"));
        GOAL_HINTS.put("stay-near-home", new Hint("blocks, normally 16", "Doesn't go far from where it appeared"));
        GOAL_HINTS.put("stroll", new Hint("speed, normally 0.8", "Walks around when it's bored"));
        GOAL_HINTS.put("look-at-players", new Hint("blocks, normally 8", "Turns its head to players"));
        GOAL_HINTS.put("look-around", new Hint("", "Looks around when it's bored"));

        TARGET_HINTS.put("base", new Hint("", "Whoever the normal mob attacks"));
        TARGET_HINTS.put("attackers", new Hint("", "Whoever hurt it"));
        TARGET_HINTS.put("top-threat", new Hint("", "Whoever did the most damage to it"));
        TARGET_HINTS.put("players", new Hint("", "Players it can see"));
        TARGET_HINTS.put("faction-enemies", new Hint("", "Enemies of its faction"));
        TARGET_HINTS.put("monsters", new Hint("", "Zombies and the like, also from other mods"));
        TARGET_HINTS.put("animals", new Hint("", "Cows, sheep and so on"));
        TARGET_HINTS.put("villagers", new Hint("", "Villagers and wandering traders"));
        TARGET_HINTS.put("masters-target", new Hint("", "Whoever its master is fighting"));
        TARGET_HINTS.put("mobs", new Hint("ids, like: zombie, goblin", "The mobs you write behind it"));
    }

    /** The boss bar's options while it's switched off, so switching it on again doesn't lose them. */
    private Map<String, Object> barOptions;
    /** The same for the senses. */
    private Map<String, Object> senseOptions;
    @Nullable private Object share;

    public MobDraft(String id, String yaml) {
        super(id, yaml);
        barOptions = mapOrEmpty(options.get("boss-bar"));
        senseOptions = mapOrEmpty(options.get("senses"));
    }

    @Override
    public String yaml() {
        tidySkills();
        return YamlText.write(Map.of(id, inOrder(ORDER, Map.of())));
    }

    // ------------------------------------------------------------------ boss bar

    public boolean hasBossBar() { return options.get("boss-bar") instanceof Map || flag("boss-bar", false); }

    public void setBossBar(boolean wanted) {
        if (!wanted) options.remove("boss-bar");
        else options.put("boss-bar", barOptions.isEmpty() ? "true" : barOptions);
    }

    public String barText(String key) { return textOf(barOptions.get(key)); }

    public boolean barFlag(String key) { return isYes(barText(key), false); }

    public void setBarText(String key, String value) {
        put(barOptions, key, value);
        if (hasBossBar()) setBossBar(true);
    }

    // ------------------------------------------------------------------ senses

    public boolean hasSenses() { return options.get("senses") instanceof Map || flag("senses", false); }

    public void setSenses(boolean wanted) {
        if (!wanted) options.remove("senses");
        else options.put("senses", senseOptions.isEmpty() ? "true" : senseOptions);
    }

    public String senseText(String key) { return textOf(senseOptions.get(key)); }

    public void setSenseText(String key, String value) {
        put(senseOptions, key, value);
        if (hasSenses()) setSenses(true);
    }

    // ------------------------------------------------------------------ goals and targets

    /** The mob's own list, or null if it does what the normal mob does. Changes to it are kept. */
    @Nullable
    public List<Object> behaviour(String key) { return options.containsKey(key) ? listIn(options, key) : null; }

    /** Starts with "base", so at first nothing changes. */
    public void startBehaviour(String key) { options.put(key, new ArrayList<>(List.of("base"))); }

    public void removeBehaviour(String key) { options.remove(key); }

    /** Makes sure there's a list we can change. */
    @SuppressWarnings("unchecked")
    private static List<Object> listIn(Map<String, Object> map, String key) {
        if (map.get(key) instanceof List<?> list) return (List<Object>) list;
        List<Object> list = new ArrayList<>(listOf(map.get(key)));
        map.put(key, list);
        return list;
    }

    /** "melee" for both {@code melee} and {@code melee: 1.2}. */
    public static String nameOf(Object item) {
        if (item instanceof Map<?, ?> map) return map.isEmpty() ? "" : map.keySet().iterator().next().toString();
        return textOf(item);
    }

    /** "1.2" for {@code melee: 1.2}. Null if it's more than that, which can only be changed in the file. */
    @Nullable
    public static String optionOf(Object item) {
        if (!(item instanceof Map<?, ?> map)) return "";
        if (map.size() != 1) return null;
        Object value = map.values().iterator().next();
        if (value instanceof String text) return text;
        if (value instanceof List<?> list && list.stream().allMatch(String.class::isInstance)) return String.join(", ", list.stream().map(String.class::cast).toList());
        return null;
    }

    public static void setOption(List<Object> list, int index, String value) {
        String name = nameOf(list.get(index));
        if (value.isBlank()) {
            list.set(index, name);
            return;
        }
        List<String> parts = List.of(value.strip().split(" *, *"));
        Map<String, Object> item = new LinkedHashMap<>();
        item.put(name, parts.size() > 1 ? new ArrayList<>(parts) : value.strip());
        list.set(index, item);
    }

    // ------------------------------------------------------------------ drops

    /** Every item that can drop. Changes to it are kept. */
    public List<Object> drops() {
        Object drops = options.get("drops");
        if (drops == null) return List.of();
        if (drops instanceof Map<?, ?> map && (map.containsKey("drops") || map.containsKey("pick"))) return listIn(mapOrEmpty(drops), "drops");
        return listIn(options, "drops");
    }

    public void addDrop() {
        if (!options.containsKey("drops")) options.put("drops", new ArrayList<>());
        drops().add(new LinkedHashMap<>(Map.of("item", "emerald")));
    }

    public void removeDrop(int index) {
        drops().remove(index);
        if (options.get("drops") instanceof List<?> list && list.isEmpty()) options.remove("drops");
    }

    /** True if it's neither an item nor a table, like a group of drops. */
    public boolean isOtherDrop(int index) { return drops().get(index) instanceof Map<?, ?> map && map.containsKey("drops"); }

    /** Without "each-player" there is no share to ask for. It comes back if they change their mind. */
    public void setDropsFor(String who) {
        setText("drops-for", who);
        if (who.isEmpty() && options.containsKey("min-damage-share")) share = options.remove("min-damage-share");
        else if (!who.isEmpty() && share != null) options.put("min-damage-share", share);
    }

    /** True if only some of them are picked each time, so they have a weight and not a chance. */
    public boolean picksDrops() { return options.get("drops") instanceof Map<?, ?> map && map.containsKey("pick"); }

    /** @param key item, table, amount, chance or weight */
    public static String dropText(Object drop, String key) {
        if (drop instanceof String text) return key.equals("item") ? text : "";
        return textOf(mapOrEmpty(drop).get(key));
    }

    public void setDropText(int index, String key, String value) {
        List<Object> drops = drops();
        Map<String, Object> drop = new LinkedHashMap<>();
        if (drops.get(index) instanceof String text) drop.put("item", text);
        else drop = mapOrEmpty(drops.get(index));
        put(drop, key, value);
        drops.set(index, drop);
    }

    // ------------------------------------------------------------------ skills

    private static final List<String> SKILL_ORDER = List.of("when", "every", "signal", "once", "if", "target", "cooldown", "do");

    /** Its skills. Changes to the list and to the skills in it are kept. */
    public List<Object> skills() { return options.containsKey("skills") ? listIn(options, "skills") : new ArrayList<>(); }

    /** A new skill at the end, which does nothing yet. Returns it so it can be changed. */
    public Map<String, Object> addSkill(String when) {
        Map<String, Object> skill = new LinkedHashMap<>();
        skill.put("when", when);
        String every = SkillParts.WHEN.get(when) == null ? "" : SkillParts.WHEN.get(when).value();
        if (!every.isEmpty()) skill.put(when.equals("timer") ? "every" : "signal", every);
        String target = SkillParts.usualTarget(when);
        if (target != null) skill.put("target", target);
        skill.put("do", new ArrayList<>());
        if (!options.containsKey("skills")) options.put("skills", new ArrayList<>());
        listIn(options, "skills").add(skill);
        return skill;
    }

    public void removeSkill(int index) {
        skills().remove(index);
        if (skills().isEmpty()) options.remove("skills");
    }

    /** Puts the options of a skill in the usual order, because new ones were added at the end. */
    @SuppressWarnings("unchecked")
    private void tidySkills() {
        for (Object each : skills()) {
            if (!(each instanceof Map<?, ?> map)) continue;
            Map<String, Object> skill = (Map<String, Object>) map;
            Map<String, Object> ordered = new LinkedHashMap<>();
            for (String key : SKILL_ORDER) if (skill.containsKey(key)) ordered.put(key, skill.get(key));
            skill.forEach(ordered::putIfAbsent);
            if (List.copyOf(ordered.keySet()).equals(List.copyOf(skill.keySet()))) continue;
            skill.clear();
            skill.putAll(ordered);
        }
    }

    /** A list inside a skill, like its "do". Made if it isn't there yet. */
    public static List<Object> listOf(Map<String, Object> skill, String key) { return listIn(skill, key); }

    /** One map in a list, after making sure it can be changed. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> mapOf(List<Object> list, int index) {
        if (!(list.get(index) instanceof LinkedHashMap)) list.set(index, new LinkedHashMap<>((Map<String, Object>) list.get(index)));
        return (Map<String, Object>) list.get(index);
    }

    /** A map inside another one, after making sure it can be changed. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> mapIn(Map<String, Object> map, String key) {
        if (!(map.get(key) instanceof LinkedHashMap)) map.put(key, new LinkedHashMap<>((Map<String, Object>) map.get(key)));
        return (Map<String, Object>) map.get(key);
    }

    /** The "if" of a skill. Made if it isn't there yet. */
    public static Map<String, Object> conditionsOf(Map<String, Object> skill) {
        if (!(skill.get("if") instanceof Map)) skill.put("if", new LinkedHashMap<>());
        return mapOrEmpty(skill.get("if"));
    }
}
