package com.example.mobwright.npc;

import com.example.mobwright.config.YamlText;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * An NPC while it's being changed in the editor. Unlike {@link NpcDefinition} it may have mistakes in it:
 * the server checks it when it's saved. Options the editor doesn't know are kept as they are.
 */
public final class NpcDraft {
    public static final class Page {
        public String name;
        public String text;
        public final List<Answer> answers = new ArrayList<>();

        Page(String name, String text) {
            this.name = name;
            this.text = text;
        }
    }

    public static final class Answer {
        public String text = "";
        /** A page name, or empty to end the talk. */
        public String goTo = "";
        /** What's under "do:", just as it was in the file. */
        private List<Object> actions = new ArrayList<>();

        /** The command it runs, or empty. Null if it does other things, which can only be changed in the file. */
        @Nullable
        public String command() {
            if (actions.isEmpty()) return "";
            boolean single = actions.size() == 1 && actions.getFirst() instanceof Map<?, ?> map && map.keySet().equals(Set.of("command"));
            Object command = single ? ((Map<?, ?>) actions.getFirst()).get("command") : null;
            return command instanceof String text ? text : null;
        }

        public void setCommand(String command) {
            actions = new ArrayList<>();
            if (!command.isBlank()) actions.add(new LinkedHashMap<>(Map.of("command", command)));
        }
    }

    private static final List<String> ORDER = List.of("name", "title", "skin", "player-skin", "slim", "model", "scale", "equipment",
            "look-at-players", "wander", "can-be-hurt", "health");

    private final String id;
    private final Map<String, Object> options;
    private final Map<String, Object> equipment;
    /** Empty if it doesn't talk. Otherwise the first one is where a talk begins. */
    public final List<Page> pages = new ArrayList<>();

    /** Reads what {@link NpcEditing} sent. */
    public NpcDraft(String id, String yaml) {
        this.id = id;
        this.options = mapOrEmpty(YamlText.read(yaml).get(id));
        this.equipment = mapOrEmpty(options.remove("equipment"));
        readPages(options.remove("dialog"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrEmpty(@Nullable Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    private static List<?> listOf(@Nullable Object value) {
        return value == null ? List.of() : value instanceof List<?> list ? list : List.of(value);
    }

    private static String textOf(@Nullable Object value) { return value instanceof String text ? text : ""; }

    private void readPages(@Nullable Object dialog) {
        if (dialog instanceof String text) pages.add(new Page(Dialog.START, text));
        mapOrEmpty(dialog).forEach((name, value) -> {
            Page page = new Page(name, value instanceof String text ? text : textOf(mapOrEmpty(value).get("text")));
            for (Object item : listOf(mapOrEmpty(value).get("answers"))) {
                Answer answer = new Answer();
                answer.text = item instanceof String text ? text : textOf(mapOrEmpty(item).get("text"));
                answer.goTo = textOf(mapOrEmpty(item).get("go-to"));
                answer.actions = new ArrayList<>(listOf(mapOrEmpty(item).get("do")));
                page.answers.add(answer);
            }
            if (name.equals(Dialog.START)) pages.addFirst(page);
            else pages.add(page);
        });
    }

    /** How it will look in the file. */
    public String yaml() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : ORDER) {
            if (key.equals("equipment")) {
                if (!equipment.isEmpty()) result.put(key, equipment);
            } else if (options.containsKey(key)) {
                result.put(key, options.get(key));
            }
        }
        options.forEach(result::putIfAbsent);
        if (!pages.isEmpty()) {
            Map<String, Object> dialog = new LinkedHashMap<>();
            for (Page page : pages) dialog.put(page.name, writePage(page));
            result.put("dialog", dialog);
        }
        return YamlText.write(Map.of(id, result));
    }

    private static Map<String, Object> writePage(Page page) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", page.text);
        List<Object> answers = new ArrayList<>();
        for (Answer answer : page.answers) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("text", answer.text);
            if (!answer.goTo.isEmpty()) entry.put("go-to", answer.goTo);
            if (!answer.actions.isEmpty()) entry.put("do", answer.actions);
            answers.add(entry);
        }
        if (!answers.isEmpty()) result.put("answers", answers);
        return result;
    }

    // ------------------------------------------------------------------ simple options

    public String text(String key) { return textOf(options.get(key)); }

    /** An empty text removes the option. */
    public void setText(String key, String value) { put(options, key, value); }

    public boolean flag(String key, boolean normally) {
        return switch (text(key).toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on" -> true;
            case "false", "no", "off" -> false;
            default -> normally;
        };
    }

    public void setFlag(String key, boolean value, boolean normally) {
        setText(key, value == normally ? "" : Boolean.toString(value));
    }

    public String gear(String slot) { return textOf(equipment.get(slot)); }

    public void setGear(String slot, String item) { put(equipment, slot, item); }

    private static void put(Map<String, Object> map, String key, String value) {
        if (value.isBlank()) map.remove(key);
        else map.put(key, value);
    }

    // ------------------------------------------------------------------ pages

    /** Adds a page with a name that isn't used yet. The first one is always "start". */
    public Page addPage() {
        String name = Dialog.START;
        for (int number = 2; find(name) != null; number++) name = "page_" + number;
        Page page = new Page(name, pages.isEmpty() ? "Hello, {player}!" : "");
        pages.add(page);
        return page;
    }

    @Nullable
    private Page find(String name) {
        return pages.stream().filter(page -> page.name.equals(name)).findFirst().orElse(null);
    }

    /** Also changes the answers that lead to it. Returns false if it can't be called that. */
    public boolean rename(Page page, String name) {
        if (page.name.equals(name)) return true;
        if (page.name.equals(Dialog.START) || !name.matches("[a-z0-9_-]+") || find(name) != null) return false;
        replaceLinks(page.name, name);
        page.name = name;
        return true;
    }

    /** Answers that led to it end the talk from now on. Removing the start page removes the whole dialog. */
    public void remove(Page page) {
        if (page.name.equals(Dialog.START)) {
            pages.clear();
            return;
        }
        pages.remove(page);
        replaceLinks(page.name, "");
    }

    private void replaceLinks(String from, String to) {
        for (Page page : pages) {
            for (Answer answer : page.answers) {
                if (answer.goTo.equals(from)) answer.goTo = to;
            }
        }
    }
}
