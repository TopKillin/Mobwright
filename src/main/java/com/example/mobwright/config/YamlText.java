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

    public static String write(Map<String, Object> content) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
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
        return new Yaml(new SafeConstructor(new LoaderOptions()), representer, options, resolver).dump(content);
    }

    /**
     * Puts {@code entry} (a whole "id:" block) into a file, in place of the old block with that id, or at the end.
     * The rest of the file stays exactly as it was, including comments.
     */
    public static String replaceEntry(String file, String id, String entry) throws YAMLException {
        String text = file.replace("\r\n", "\n");
        Node root = compose(text);
        if (root == null) return text.isBlank() ? entry : endWithNewLine(text) + entry;
        if (!(root instanceof MappingNode mapping)) throw new YAMLException("this file isn't a list of entries");

        List<String> lines = new ArrayList<>(List.of(text.split("\n", -1)));
        List<NodeTuple> entries = mapping.getValue();
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i).getKeyNode() instanceof ScalarNode key) || !key.getValue().equals(id)) continue;
            int from = key.getStartMark().getLine();
            int to = i + 1 < entries.size() ? entries.get(i + 1).getKeyNode().getStartMark().getLine() : lines.size();
            // Comments and empty lines right above the next entry belong to that one.
            while (to > from + 1 && lines.get(to - 1).matches("\\s*|#.*")) to--;
            List<String> result = new ArrayList<>(lines.subList(0, from));
            result.addAll(List.of(entry.stripTrailing().split("\n", -1)));
            result.addAll(lines.subList(to, lines.size()));
            return endWithNewLine(String.join("\n", result));
        }
        return endWithNewLine(text) + "\n" + entry;
    }

    private static String endWithNewLine(String text) { return text.endsWith("\n") ? text : text + "\n"; }

    private YamlText() {}
}
