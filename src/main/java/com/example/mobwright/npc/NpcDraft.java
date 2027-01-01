package com.example.mobwright.npc;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.editor.Draft;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** An NPC while it's being changed in the editor. See {@link Draft}. */
public final class NpcDraft extends Draft {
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
        /** Options the editor doesn't show. */
        private Map<String, Object> other = new LinkedHashMap<>();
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

        /** With "needs" in it, if not everyone sees this answer. */
        public Map<String, Object> options() { return other; }

        public void setCommand(String command) {
            actions = new ArrayList<>();
            if (!command.isBlank()) actions.add(new LinkedHashMap<>(Map.of("command", command)));
        }
    }

    private static final List<String> ORDER = List.of("name", "title", "skin", "player-skin", "slim", "model", "looks-like", "scale", "equipment",
            "look-at-players", "wander", "can-be-hurt", "health", "faction", "rank", "role", "keep-distance", "skills");

    /** Its job, or empty. */
    private String role = "";
    /** The options of every job that was chosen so far, so trying another one doesn't lose them. */
    private final Map<String, Map<String, Object>> roleOptions = new HashMap<>();
    /** Empty if it doesn't talk. Otherwise the first one is where a talk begins. */
    public final List<Page> pages = new ArrayList<>();

    /** Reads what {@link com.example.mobwright.editor.Editing} sent. */
    public NpcDraft(String id, String yaml) {
        super(id, yaml);
        Object job = options.remove("role");
        Map<String, Object> jobOptions = mapOrEmpty(job);
        role = job instanceof String text ? text : textOf(jobOptions.remove("type"));
        if (!role.isEmpty()) roleOptions.put(role, jobOptions);
        readPages(options.remove("dialog"));
    }

    private void readPages(@Nullable Object dialog) {
        if (dialog instanceof String text) pages.add(new Page(Dialog.START, text));
        mapOrEmpty(dialog).forEach((name, value) -> {
            Page page = new Page(name, value instanceof String text ? text : textOf(mapOrEmpty(value).get("text")));
            for (Object item : listOf(mapOrEmpty(value).get("answers"))) {
                Answer answer = new Answer();
                answer.text = item instanceof String text ? text : textOf(mapOrEmpty(item).get("text"));
                answer.goTo = textOf(mapOrEmpty(item).get("go-to"));
                answer.actions = new ArrayList<>(listOf(mapOrEmpty(item).get("do")));
                answer.other = new LinkedHashMap<>(mapOrEmpty(item));
                answer.other.keySet().removeAll(Set.of("text", "go-to", "do"));
                page.answers.add(answer);
            }
            if (name.equals(Dialog.START)) pages.addFirst(page);
            else pages.add(page);
        });
    }

    @Override
    public String yaml() {
        tidySkills();
        Map<String, Object> result = inOrder(ORDER, role.isEmpty() ? Map.of() : Map.of("role", writeRole()));
        if (!pages.isEmpty()) {
            Map<String, Object> dialog = new LinkedHashMap<>();
            for (Page page : pages) dialog.put(page.name, writePage(page));
            result.put("dialog", dialog);
        }
        return YamlText.write(Map.of(id, result));
    }

    private Object writeRole() {
        if (roleOptions().isEmpty()) return role;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", role);
        result.putAll(roleOptions());
        return result;
    }

    private static Map<String, Object> writePage(Page page) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", page.text);
        List<Object> answers = new ArrayList<>();
        for (Answer answer : page.answers) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("text", answer.text);
            if (!answer.goTo.isEmpty()) entry.put("go-to", answer.goTo);
            entry.putAll(answer.other);
            if (!answer.actions.isEmpty()) entry.put("do", answer.actions);
            answers.add(entry);
        }
        if (!answers.isEmpty()) result.put("answers", answers);
        return result;
    }

    /** One that casts at who it fights shouldn't run up to them, unless it has something in its hand to hit with. */
    @Override
    public Map<String, Object> addSpell(String spell, String when) {
        if (List.of("timer", "fight").contains(when) && !options.containsKey("keep-distance") && gear("hand").isEmpty()) setText("keep-distance", "8");
        return super.addSpell(spell, when);
    }

    // ------------------------------------------------------------------ job

    public String role() { return role; }

    public void setRole(String role) { this.role = role; }

    /** The options of its job. */
    public Map<String, Object> roleOptions() { return roleOptions.computeIfAbsent(role, key -> new LinkedHashMap<>()); }

    public String roleText(String key) { return textOf(roleOptions().get(key)); }

    public void setRoleText(String key, String value) { put(roleOptions(), key, value); }

    /** True if a worker has this job, with or without options. */
    public boolean hasJob(String job) {
        return jobs().stream().anyMatch(each -> each.equals(job) || each instanceof Map<?, ?> map && map.containsKey(job));
    }

    /** New ones go to the end, so they are less important. */
    public void setJob(String job, boolean wanted) {
        List<Object> jobs = jobs();
        jobs.removeIf(each -> {
            if (each instanceof Map<?, ?> map) map.remove(job);
            return each.equals(job) || each instanceof Map<?, ?> map && map.isEmpty();
        });
        if (wanted) jobs.add(job);
        if (jobs.isEmpty()) roleOptions().remove("jobs");
        else roleOptions().put("jobs", jobs);
    }

    private List<Object> jobs() {
        List<Object> jobs = new ArrayList<>();
        for (Object each : listOf(roleOptions().get("jobs"))) {
            if (each instanceof String text) jobs.addAll(List.of(text.split(" *, *")));
            else jobs.add(each);
        }
        return jobs;
    }

    /** A trader's trades, as they are in the file. To change one, use the methods below. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> trades() {
        List<Map<String, Object>> trades = new ArrayList<>();
        for (Object trade : listOf(roleOptions().get("trades"))) {
            if (trade instanceof Map) trades.add((Map<String, Object>) trade);
        }
        return trades;
    }

    public void addTrade() {
        List<Object> trades = new ArrayList<>(trades());
        trades.add(new LinkedHashMap<>(Map.of("item", "3 bread", "price", "1 emerald")));
        roleOptions().put("trades", trades);
    }

    public void removeTrade(int number) {
        List<Object> trades = new ArrayList<>(trades());
        trades.remove(number);
        if (trades.isEmpty()) roleOptions().remove("trades");
        else roleOptions().put("trades", trades);
    }

    public static String tradeItem(Map<String, Object> trade) { return textOf(trade.get("item")); }

    public static void setTradeItem(Map<String, Object> trade, String item) { put(trade, "item", item); }

    /** @param which 0 or 1, because a price can be two different items */
    public static String price(Map<String, Object> trade, int which) {
        List<?> price = listOf(trade.get("price"));
        return which < price.size() ? textOf(price.get(which)) : "";
    }

    public static void setPrice(Map<String, Object> trade, int which, String item) {
        List<String> price = new ArrayList<>(List.of(price(trade, 0), price(trade, 1)));
        price.set(which, item);
        price.removeIf(String::isBlank);
        if (price.isEmpty()) trade.remove("price");
        else trade.put("price", price.size() == 1 ? price.getFirst() : price);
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
