package com.example.mobwright.config;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.resolver.Resolver;

import javax.annotation.Nullable;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Changes YAML files for the in-game editor. ({@link ConfigNode} is for reading them.)
 *
 * The contents are maps, lists and texts. Numbers and true/false stay texts too, so nothing is written back
 * differently than it was: YAML would happily turn 0123 into 83 and 12:30 into 750.
 */
public final class YamlText {
    private static final int MAX_DEPTH = 30;

    /** Reads a file or part of one. Empty options are left out. */
    public static Map<String, Object> read(String text) throws YAMLException {
        Node root = compose(text);
        if (root == null) return new LinkedHashMap<>();
        if (!(root instanceof MappingNode)) throw new YAMLException("this should be a list of 'name: value' lines");
        return asMap(plain(root, 0));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(@Nullable Object value) {
        return value == null ? new LinkedHashMap<>() : (Map<String, Object>) value;
    }

    @Nullable
    private static Node compose(String text) {
        return new Yaml(new SafeConstructor(new LoaderOptions())).compose(new StringReader(text));
    }

    @Nullable
    private static Object plain(Node node, int depth) {
        // Also catches a part of the file that contains itself.
        if (depth > MAX_DEPTH) throw new YAMLException("this is nested too deeply");
        if (node instanceof MappingNode mapping) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (NodeTuple tuple : mapping.getValue()) {
                if (!(tuple.getKeyNode() instanceof ScalarNode key)) throw new YAMLException("an option name isn't plain text");
                Object value = plain(tuple.getValueNode(), depth + 1);
                if (value != null) map.put(key.getValue(), value);
            }
            return map;
        }
        if (node instanceof SequenceNode sequence) {
            List<Object> list = new ArrayList<>();
            for (Node item : sequence.getValue()) {
                Object value = plain(item, depth + 1);
                if (value != null) list.add(value);
            }
            return list;
        }
        return Tag.NULL.equals(node.getTag()) ? null : ((ScalarNode) node).getValue();
    }

    public static String write(Map<String, Object> content) { return yaml(DumperOptions.FlowStyle.BLOCK).dump(content); }

    /**
     * One value on one line, for a box in the editor. A map loses its outer { }, so it looks like {@code id: poison, seconds: 4}.
     * Text stays as it is, unless it would be read back as something else.
     */
    public static String flow(@Nullable Object value) {
        if (value == null) return "";
        if (value instanceof String text) return looksLikeMore(text) ? "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : text;
        String text = yaml(DumperOptions.FlowStyle.FLOW).dump(value).strip();
        return value instanceof Map && text.startsWith("{") && text.endsWith("}") ? text.substring(1, text.length() - 1).strip() : text;
    }

    /** Reads what {@link #flow} wrote, or what a player typed. Null for nothing. */
    @Nullable
    public static Object readFlow(String text) throws YAMLException {
        String value = text.strip();
        if (value.isEmpty()) return null;
        if (!looksLikeMore(value)) return value;
        Object read = read("value: " + (value.matches(KEY + ".*") ? "{" + value + "}" : value)).get("value");
        if (read == null) throw new YAMLException("that's empty");
        return read;
    }

    /** Like "id: poison". Small letters only, so normal text with a colon in it stays text. */
    private static final String KEY = "[a-z][a-z0-9_-]*:(\\s.*|$)";

    private static boolean looksLikeMore(String text) {
        return text.matches(KEY + ".*") || text.matches("[\\[{\"'].*") || !text.equals(text.strip());
    }

    private static Yaml yaml(DumperOptions.FlowStyle style) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(style);
        options.setIndent(2);
        options.setIndicatorIndent(2);
        options.setIndentWithIndicator(true);
        options.setWidth(10000); // don't break long lines
        options.setSplitLines(false);
        options.setLineBreak(DumperOptions.LineBreak.UNIX);
        Representer representer = new Representer(options) {
            @Override
            protected Node representScalar(Tag tag, String value, DumperOptions.ScalarStyle style) {
                // Text with several lines looks best as "text: |" with the lines below it.
                return super.representScalar(tag, value, value.contains("\n") ? DumperOptions.ScalarStyle.LITERAL : style);
            }
        };
        // Normally "5" and "true" get quotes to show they are texts. Only an empty-looking one really needs them.
        Resolver resolver = new Resolver() {
            @Override
            protected void addImplicitResolvers() {
                addImplicitResolver(Tag.NULL, NULL, "~nN\0");
                addImplicitResolver(Tag.NULL, EMPTY, null);
            }
        };
        return new Yaml(new SafeConstructor(new LoaderOptions()), representer, options, resolver);
    }

    /**
     * Puts {@code entry} (a whole "id:" block) into a file, in place of the old block with that id, or at the end.
     * The rest of the file stays exactly as it was, including comments. So do the options of this entry that didn't change.
     *
     * @param entry null to take the old one out
     */
    public static String replaceEntry(String file, String id, @Nullable String entry) throws YAMLException {
        String text = file.replace("\r\n", "\n");
        Node root = compose(text);
        if (root == null) return entry == null ? text : text.isBlank() ? entry : endWithNewLine(text) + entry;
        if (!(root instanceof MappingNode mapping)) throw new YAMLException("this file isn't a list of entries");

        List<String> lines = List.of(text.split("\n", -1));
        int index = indexOf(mapping, id);
        if (index < 0) return entry == null ? text : endWithNewLine(text) + "\n" + entry;
        int from = lineOf(mapping, index, lines.size());
        int to = endOf(mapping, index, lines, lines.size());
        List<String> result = new ArrayList<>(lines.subList(0, from));
        if (entry != null) result.addAll(merge(lines.subList(0, to), mapping.getValue().get(index), id, entry));
        // Otherwise there would be two empty lines where it was.
        else if (to < lines.size() && lines.get(to).isBlank() && (from == 0 || lines.get(from - 1).isBlank())) to++;
        result.addAll(lines.subList(to, lines.size()));
        return endWithNewLine(String.join("\n", result));
    }

    /** The text of one "id:" block, or null if it isn't there. */
    @Nullable
    public static String entry(String file, String id) throws YAMLException {
        String text = file.replace("\r\n", "\n");
        if (!(compose(text) instanceof MappingNode mapping)) return null;
        List<String> lines = List.of(text.split("\n", -1));
        int index = indexOf(mapping, id);
        return index < 0 ? null : endWithNewLine(String.join("\n", lines.subList(lineOf(mapping, index, lines.size()), endOf(mapping, index, lines, lines.size()))));
    }

    private static int indexOf(MappingNode mapping, String key) {
        for (int i = 0; i < mapping.getValue().size(); i++) {
            if (mapping.getValue().get(i).getKeyNode() instanceof ScalarNode name && name.getValue().equals(key)) return i;
        }
        return -1;
    }

    /** The line where something in a mapping starts. After the last one that's {@code end}. */
    private static int lineOf(MappingNode mapping, int index, int end) {
        return index < mapping.getValue().size() ? mapping.getValue().get(index).getKeyNode().getStartMark().getLine() : end;
    }

    /** The first line that isn't part of it any more. Comments and empty lines right above the next one belong to that one. */
    private static int endOf(MappingNode mapping, int index, List<String> lines, int end) {
        int next = lineOf(mapping, index + 1, end);
        int to = next;
        while (to > lineOf(mapping, index, end) + 1 && lines.get(to - 1).matches("\\s*(#.*)?")) to--;
        // Except comments that are indented more. They're inside this one.
        int column = mapping.getValue().get(index).getKeyNode().getStartMark().getColumn();
        while (to < next && lines.get(to).matches(" {" + (column + 1) + ",}#.*")) to++;
        return to;
    }

    /**
     * The new lines of an entry. Options that are the same as before keep their old lines, with their comments and layout.
     *
     * @param lines the old file, up to the end of the old entry
     */
    private static List<String> merge(List<String> lines, NodeTuple old, String id, String entry) {
        List<String> plain = List.of(entry.stripTrailing().split("\n", -1));
        int from = old.getKeyNode().getStartMark().getLine();
        Map<String, Object> wanted = asMap(read(entry).get(id) instanceof Map<?, ?> map ? map : null);
        if (!(old.getValueNode() instanceof MappingNode options) || options.getValue().isEmpty() || wanted.isEmpty()) return plain;
        int column = options.getValue().getFirst().getKeyNode().getStartMark().getColumn();
        for (int i = 0; i < options.getValue().size(); i++) {
            // Written on one line, like "tom: { name: Tom }". Not worth the trouble.
            if (lineOf(options, i, 0) <= (i == 0 ? from : lineOf(options, i - 1, 0))) return plain;
        }

        List<String> result = new ArrayList<>(lines.subList(from, lineOf(options, 0, 0)));
        Map<String, Object> before = asMap(plain(options, 0));
        List<String> left = new ArrayList<>(wanted.keySet());
        for (int i = 0; i < options.getValue().size(); i++) {
            int start = lineOf(options, i, lines.size());
            int end = endOf(options, i, lines, lines.size());
            String key = ((ScalarNode) options.getValue().get(i).getKeyNode()).getValue();
            Object value = wanted.get(key);
            if (value != null && value.equals(before.get(key))) result.addAll(lines.subList(start, end));
            else if (value != null) result.addAll(writeOption(key, value, column));
            // New options go right behind the one they follow in the new version.
            if (value != null) {
                int next = left.indexOf(key) + 1;
                left.set(next - 1, "");
                while (next < left.size() && !before.containsKey(left.get(next)) && !left.get(next).isEmpty()) {
                    result.addAll(writeOption(left.get(next), wanted.get(left.get(next)), column));
                    left.set(next++, "");
                }
            }
            result.addAll(lines.subList(end, lineOf(options, i + 1, lines.size())));
        }
        for (String key : left) {
            if (!key.isEmpty()) result.addAll(writeOption(key, wanted.get(key), column));
        }
        // Something unusual, like parts of the file that refer to each other.
        Object merged;
        try {
            merged = read(String.join("\n", result)).get(id);
        } catch (YAMLException e) {
            return plain;
        }
        return wanted.equals(merged) ? result : plain;
    }

    private static List<String> writeOption(String key, Object value, int column) {
        return List.of(write(Map.of(key, value)).stripTrailing().split("\n", -1)).stream()
                .map(line -> line.isEmpty() ? line : " ".repeat(column) + line).toList();
    }

    private static String endWithNewLine(String text) { return text.endsWith("\n") ? text : text + "\n"; }

    private YamlText() {}
}
