package com.example.mobwright.config;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

import javax.annotation.Nullable;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One piece of a YAML file that remembers where it came from, so mistakes can be reported like
 * "brutes.yml line 14 (ember_brute > skills #1): ...".
 *
 * A node is either a map (key: value lines), a list (- items) or a single value.
 * The reading methods never throw. When something is wrong they note the problem and return the default.
 * Call {@link #finish()} when done with a map: it reports every option nobody asked for (typos).
 */
public final class ConfigNode {
    private final Problems problems;
    private final String file;
    private final String where;
    private final int line;

    @Nullable private final Map<String, ConfigNode> map;
    @Nullable private final List<ConfigNode> list;
    @Nullable private final String value;
    /** Set when the value was written like {@code &6Name} without quotes. YAML swallows the "&6Name" part. */
    private final boolean lostColorCode;

    /** Options the code has asked for. Doubles as the list of valid options for "did you mean". */
    private final Set<String> asked = new LinkedHashSet<>();

    private ConfigNode(Problems problems, String file, String where, int line, @Nullable Map<String, ConfigNode> map,
                       @Nullable List<ConfigNode> list, @Nullable String value, boolean lostColorCode) {
        this.problems = problems;
        this.file = file;
        this.where = where;
        this.line = line;
        this.map = map;
        this.list = list;
        this.value = value;
        this.lostColorCode = lostColorCode;
    }

    // ------------------------------------------------------------------ reading a file

    /** Reads a whole file. Returns null (and notes the problem) if it isn't valid YAML. Empty files give an empty map. */
    @Nullable
    public static ConfigNode parseFile(String file, String text, String kind, Problems problems) {
        Node root;
        try {
            root = new Yaml(new SafeConstructor(new LoaderOptions())).compose(new StringReader(text));
        } catch (MarkedYAMLException e) {
            int line = e.getProblemMark() == null ? 0 : e.getProblemMark().getLine() + 1;
            problems.error(file, line, "", explain(e, text, line));
            return null;
        } catch (YAMLException e) {
            problems.error(file, 0, "", "this isn't valid YAML: " + e.getMessage());
            return null;
        }
        if (root == null) return new ConfigNode(problems, file, "", 0, new LinkedHashMap<>(), null, null, false);
        ConfigNode node = wrap(root, problems, file, "", new ArrayList<>());
        if (node == null || node.map == null) {
            problems.error(file, 1, "", "the file should be a list of " + kind + "s, each starting with its id, like 'my_" + kind + ":'");
            return null;
        }
        return node;
    }

    /** A piece of a file that another mod is reading. Null for an empty value. */
    @Nullable
    public static ConfigNode of(Node node, Problems problems, String file, String where) { return wrap(node, problems, file, where, new ArrayList<>()); }

    private static String explain(MarkedYAMLException e, String text, int line) {
        String[] lines = text.split("\n", -1);
        if (line > 0 && line <= lines.length && lines[line - 1].matches("^ *\t.*")) {
            return "this line is indented with a tab. YAML only allows spaces.";
        }
        return "this isn't valid YAML: " + e.getProblem()
                + ". Check the indentation, quotes and brackets on this line and the one above.";
    }

    /** Returns null for empty values ("key:" with nothing after it). */
    @Nullable
    private static ConfigNode wrap(Node node, Problems problems, String file, String where, List<Node> parents) {
        int line = node.getStartMark().getLine() + 1;
        if (parents.contains(node)) {
            problems.error(file, line, where, "this part of the file contains itself");
            return null;
        }
        parents.add(node);
        try {
            if (node instanceof MappingNode mapping) {
                Map<String, ConfigNode> map = new LinkedHashMap<>();
                for (NodeTuple tuple : mapping.getValue()) {
                    int keyLine = tuple.getKeyNode().getStartMark().getLine() + 1;
                    if (!(tuple.getKeyNode() instanceof ScalarNode keyNode)) {
                        problems.error(file, keyLine, where, "this option name isn't plain text");
                        continue;
                    }
                    String key = keyNode.getValue();
                    if (map.containsKey(key)) problems.error(file, keyLine, where, "'" + key + "' is written twice");
                    ConfigNode child = wrap(tuple.getValueNode(), problems, file, join(where, key), parents);
                    if (child != null) map.put(key, child);
                }
                return new ConfigNode(problems, file, where, line, map, null, null, false);
            }
            if (node instanceof SequenceNode sequence) {
                List<ConfigNode> list = new ArrayList<>();
                for (Node item : sequence.getValue()) {
                    ConfigNode child = wrap(item, problems, file, where + " #" + (list.size() + 1), parents);
                    if (child != null) list.add(child);
                }
                return new ConfigNode(problems, file, where, line, null, list, null, false);
            }
            if (Tag.NULL.equals(node.getTag())) return null;
            String anchor = node.getAnchor();
            boolean lost = anchor != null && anchor.matches("(?s)[0-9a-fk-orA-FK-OR#].*");
            return new ConfigNode(problems, file, where, line, null, null, ((ScalarNode) node).getValue(), lost);
        } finally {
            parents.remove(parents.size() - 1);
        }
    }

    private static String join(String where, String key) { return where.isEmpty() ? key : where + " > " + key; }

    // ------------------------------------------------------------------ basics

    public String file() { return file; }
    public int line() { return line; }
    public boolean isMap() { return map != null; }
    public boolean isList() { return list != null; }
    public boolean isValue() { return value != null; }

    public void error(String message) { problems.error(file, line, where, message); }
    public void warn(String message) { problems.warn(file, line, where, message); }

    /** The keys of a map, in file order. */
    public List<String> keys() { return map == null ? List.of() : List.copyOf(map.keySet()); }

    public boolean has(String key) {
        asked.add(key);
        return map != null && map.containsKey(key);
    }

    /** The node under this key, or null if it isn't there. */
    @Nullable
    public ConfigNode get(String key) {
        asked.add(key);
        return map == null ? null : map.get(key);
    }

    /**
     * Lets options be written short. {@code ignite: 4} is read as {@code ignite: { seconds: 4 }}
     * when mainOption is "seconds".
     */
    public ConfigNode asOptions(String mainOption) {
        return map != null ? this : wrapped(mainOption);
    }

    /** A group of options with just this one in it. */
    public ConfigNode wrapped(String option) {
        Map<String, ConfigNode> wrapped = new LinkedHashMap<>();
        wrapped.put(option, this);
        return new ConfigNode(problems, file, where, line, wrapped, null, null, false);
    }

    /** A node at the same place in the file, but without any options. */
    public ConfigNode empty() { return new ConfigNode(problems, file, where, line, new LinkedHashMap<>(), null, null, false); }

    /** A number that changes when anything in here changes. It's the same every time the game starts. */
    public int fingerprint() {
        if (map != null) {
            int result = 1;
            for (Map.Entry<String, ConfigNode> entry : map.entrySet()) result = 31 * (31 * result + entry.getKey().hashCode()) + entry.getValue().fingerprint();
            return result;
        }
        if (list == null) return String.valueOf(value).hashCode();
        int result = 2;
        for (ConfigNode item : list) result = 31 * result + item.fingerprint();
        return result;
    }

    /** Reports every option that nothing asked for. */
    public void finish() {
        if (map == null) return;
        map.forEach((key, child) -> {
            if (!asked.contains(key)) {
                problems.error(file, child.line, where, "there is no option '" + key + "' here." + Suggest.closest(key, asked));
            }
        });
    }

    // ------------------------------------------------------------------ this node as a value

    /** This node as text, or null (with a problem) if it's a map or list. */
    @Nullable
    public String asText() {
        if (value == null) {
            error("this should be a single value, not a " + (map != null ? "group of options" : "list"));
            return null;
        }
        if (lostColorCode) {
            error("text starting with & needs quotes around it, like \"&6Name\"");
            return null;
        }
        return value.trim();
    }

    @Nullable
    private Double asNumber() {
        String text = asText();
        if (text == null) return null;
        try {
            double number = Double.parseDouble(text);
            if (Double.isFinite(number)) return number;
        } catch (NumberFormatException ignored) {
            // reported below
        }
        error("'" + text + "' isn't a number");
        return null;
    }

    private double checkRange(double number, double min, double max, double fallback) {
        if (number >= min && number <= max) return number;
        error("must be between " + pretty(min) + " and " + pretty(max) + ", but is " + pretty(number));
        return fallback;
    }

    private static String pretty(double number) {
        return number == Math.rint(number) && Math.abs(number) < 1e15 ? Long.toString((long) number) : Double.toString(number);
    }

    // ------------------------------------------------------------------ options inside this map

    @Nullable
    public String text(String key, @Nullable String fallback) {
        ConfigNode node = get(key);
        if (node == null) return fallback;
        String text = node.asText();
        return text == null ? fallback : text;
    }

    /** Like {@link #text} but the option has to be there. Returns null (with a problem) when it's missing. */
    @Nullable
    public String requiredText(String key) {
        if (!has(key)) {
            error("'" + key + "' is missing");
            return null;
        }
        return text(key, null);
    }

    public double number(String key, double fallback, double min, double max) {
        ConfigNode node = get(key);
        if (node == null) return fallback;
        Double number = node.asNumber();
        return number == null ? fallback : node.checkRange(number, min, max, fallback);
    }

    public double requiredNumber(String key, double min, double max) {
        if (!has(key)) {
            error("'" + key + "' is missing");
            return min;
        }
        return number(key, min, min, max);
    }

    public int integer(String key, int fallback, int min, int max) {
        ConfigNode node = get(key);
        if (node == null) return fallback;
        Double number = node.asNumber();
        if (number == null) return fallback;
        if (number != Math.rint(number)) {
            node.error("must be a whole number, but is " + number);
            return fallback;
        }
        return (int) node.checkRange(number, min, max, fallback);
    }

    public boolean bool(String key, boolean fallback) {
        ConfigNode node = get(key);
        if (node == null) return fallback;
        String text = node.asText();
        if (text == null) return fallback;
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on" -> true;
            case "false", "no", "off" -> false;
            default -> {
                node.error("must be true or false, but is '" + text + "'");
                yield fallback;
            }
        };
    }

    /** A chance: 0.3 or 30%. */
    public double chance(String key, double fallback) {
        ConfigNode node = get(key);
        if (node == null) return fallback;
        Amount amount = node.asAmount();
        if (amount == null) return fallback;
        double chance = amount.percent() ? amount.number() / 100 : amount.number();
        if (chance < 0 || chance > 1) {
            node.error("a chance goes from 0 to 1 (0.3) or from 0% to 100% (30%)");
            return fallback;
        }
        return chance;
    }

    /** A number that may be a percentage: "20" or "50%". */
    public record Amount(double number, boolean percent) {}

    @Nullable
    public Amount amount(String key) {
        ConfigNode node = get(key);
        return node == null ? null : node.asAmount();
    }

    @Nullable
    public Amount asAmount() {
        String text = asText();
        if (text == null) return null;
        boolean percent = text.endsWith("%");
        try {
            double number = Double.parseDouble(percent ? text.substring(0, text.length() - 1).trim() : text);
            if (Double.isFinite(number)) return new Amount(number, percent);
        } catch (NumberFormatException ignored) {
            // reported below
        }
        error("'" + text + "' should be a number like 20 or a percentage like 50%");
        return null;
    }

    /** A whole number or a range like 1-3. */
    public Range range(String key, int fallback, int min, int max) {
        Range normal = new Range(fallback, fallback);
        ConfigNode node = get(key);
        if (node == null) return normal;
        String text = node.asText();
        if (text == null) return normal;
        if (!text.matches("\\d{1,9}( *- *\\d{1,9})?")) {
            node.error("'" + text + "' should be a whole number like 2 or a range like 1-3");
            return normal;
        }
        String[] parts = text.split("-");
        int low = Integer.parseInt(parts[0].trim());
        int high = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : low;
        if (low > high) {
            node.error("the smaller number goes first: " + high + "-" + low);
            return normal;
        }
        if (low < min || high > max) {
            node.error("must be between " + min + " and " + max);
            return normal;
        }
        return new Range(low, high);
    }

    /** The items of a list. A single value counts as a list with one item. */
    public List<ConfigNode> items(String key) {
        ConfigNode node = get(key);
        if (node == null) return List.of();
        return node.list != null ? node.list : List.of(node);
    }
}
