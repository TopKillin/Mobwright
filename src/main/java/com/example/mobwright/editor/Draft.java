package com.example.mobwright.editor;

import com.example.mobwright.config.YamlText;

import javax.annotation.Nullable;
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
}
