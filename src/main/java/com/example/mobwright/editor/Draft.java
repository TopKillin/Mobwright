package com.example.mobwright.editor;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.skill.SkillParts;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A mob or NPC while it's being changed in an editor. It may have mistakes in it: the server checks it when it's saved.
 * Options the editor doesn't know are kept as they are.
 */
public abstract class Draft {
    protected final String id;
    protected final Map<String, Object> options;

    /** Reads what {@link Editing} sent. */
    protected Draft(String id, String yaml) {
        this.id = id;
        this.options = mapOrEmpty(YamlText.read(yaml).get(id));
    }

    /** How it will look in the file. */
    public abstract String yaml();

    /**
     * @param order the options that come first, in this order
     * @param more  options that aren't in {@link #options}
     */
    protected Map<String, Object> inOrder(List<String> order, Map<String, Object> more) {
        Map<String, Object> all = new LinkedHashMap<>(options);
        all.putAll(more);
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : order) {
            if (all.containsKey(key)) result.put(key, all.get(key));
        }
        all.forEach(result::putIfAbsent);
        return result;
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> mapOrEmpty(@Nullable Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    protected static List<?> listOf(@Nullable Object value) {
        return value == null ? List.of() : value instanceof List<?> list ? list : List.of(value);
    }

    protected static String textOf(@Nullable Object value) { return value instanceof String text ? text : ""; }

    protected static void put(Map<String, Object> map, String key, String value) {
        if (value.isBlank()) map.remove(key);
        else map.put(key, value);
    }

    public String text(String key) { return textOf(options.get(key)); }

    /** An empty text removes the option. */
    public void setText(String key, String value) { put(options, key, value); }

    /** True if it's more than one value, which can only be changed in the file. */
    public boolean isComplicated(String key) { return options.containsKey(key) && !(options.get(key) instanceof String); }

    public boolean flag(String key, boolean normally) { return isYes(text(key), normally); }

    protected static boolean isYes(String value, boolean normally) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on" -> true;
            case "false", "no", "off" -> false;
            default -> normally;
        };
    }

    public void setFlag(String key, boolean value, boolean normally) {
        setText(key, value == normally ? "" : Boolean.toString(value));
    }

    public String gear(String slot) { return textOf(mapOrEmpty(options.get("equipment")).get(slot)); }

    public void setGear(String slot, String item) {
        Map<String, Object> equipment = mapOrEmpty(options.get("equipment"));
        put(equipment, slot, item);
        if (equipment.isEmpty()) options.remove("equipment");
        else options.put("equipment", equipment);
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

    /** A new skill that casts a spell from the Spellwright mod, ready to use. */
    public Map<String, Object> addSpell(String spell, String when) {
        Map<String, Object> skill = addSkill(when);
        // Every few seconds, at whoever it's fighting. Without a fight nothing happens.
        if (when.equals("timer")) skill.put("target", "target");
        else skill.putIfAbsent("target", "self");
        // A spell that hits something counts as an attack too, so it would never stop.
        if (List.of("attack", "hurt").contains(when)) skill.put("cooldown", "3");
        listOf(skill, "do").add(new LinkedHashMap<>(Map.of("cast-spell", spell)));
        return skill;
    }

    public void removeSkill(int index) {
        skills().remove(index);
        if (skills().isEmpty()) options.remove("skills");
    }

    /** Puts the options of a skill in the usual order, because new ones were added at the end. */
    @SuppressWarnings("unchecked")
    protected void tidySkills() {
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

    /** A map inside another one, after making sure it can be changed. Made if it isn't there yet, or if there's something else. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> mapIn(Map<String, Object> map, String key) {
        if (!(map.get(key) instanceof LinkedHashMap)) map.put(key, new LinkedHashMap<>(mapOrEmpty(map.get(key))));
        return (Map<String, Object>) map.get(key);
    }

    /** The "if" of a skill. Made if it isn't there yet. */
    public static Map<String, Object> conditionsOf(Map<String, Object> skill) {
        if (!(skill.get("if") instanceof Map)) skill.put("if", new LinkedHashMap<>());
        return mapOrEmpty(skill.get("if"));
    }

    /** Makes sure there's a list we can change. */
    @SuppressWarnings("unchecked")
    protected static List<Object> listIn(Map<String, Object> map, String key) {
        if (map.get(key) instanceof List<?> list) return (List<Object>) list;
        List<Object> list = new ArrayList<>(listOf(map.get(key)));
        map.put(key, list);
        return list;
    }
}
