package com.example.mobwright.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YamlTextTest {
    @Test
    void writesBackWhatItRead() {
        Map<String, Object> content = Map.of("a", Map.of(
                "color", "&6Gold", "number", "0123", "time", "12:30", "flag", "yes", "nothing", "null", "empty", "",
                "lines", "one\n  two: #3\n\nfour", "trailing", " x ", "list", List.of("- a", Map.of("b", "'c'"), "{player}")));
        assertEquals(content, YamlText.read(YamlText.write(content)));
        String text = YamlText.write(Map.of("a", Map.of("flag", "true")));
        assertEquals("a:\n  flag: true\n", text, "no needless quotes");
    }

    @Test
    void replacesOnlyOneEntry() {
        String file = """
                # top
                first:   # mine
                  name: A
                  # inside

                # about second
                "second": { name: B }   # kept

                third:
                  text: |
                    second:
                """;
        assertEquals("""
                # top
                first:   # mine
                  name: New
                  # inside

                # about second
                "second": { name: B }   # kept

                third:
                  text: |
                    second:
                """, YamlText.replaceEntry(file, "first", "first:\n  name: New\n"));
        String changed = YamlText.replaceEntry(file.replace("\n", "\r\n"), "second", "second:\n  name: New\n");
        assertTrue(changed.contains("# about second\nsecond:\n  name: New\n\nthird:\n"), changed);
        assertTrue(changed.startsWith("# top\nfirst:   # mine\n"), changed);
        String added = YamlText.replaceEntry(file, "fourth", "fourth:\n  name: D\n");
        assertTrue(added.startsWith(file) && added.endsWith("fourth:\n  name: D\n"), added);
        assertTrue(YamlText.replaceEntry(file, "first", null).startsWith("# top\n\n# about second\n"));
        assertEquals("first:   # mine\n  name: A\n  # inside\n", YamlText.entry(file, "first"));
        assertNull(YamlText.entry(file, "name"));
        assertEquals("x:\n  y: 1\n", YamlText.replaceEntry("", "x", "x:\n  y: 1\n"));
        assertThrows(YAMLException.class, () -> YamlText.replaceEntry("a: [", "x", "x: 1\n"));
    }
}
