package com.example.mobwright.config;

import com.example.mobwright.link.RolesLink;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * What a player has to be: {@code needs: { class: fire_mage, job-level: { smith: 10 }, magic-level: 5 }}. All of it has to be
 * true. Classes and jobs come from Spellwright. Without that mod nothing is checked, so nobody is locked out.
 */
public record Needs(List<Need> all) {
    public static final Needs NONE = new Needs(List.of());
    private static final List<String> OPTIONS = List.of("class", "job-level", "magic-level");

    private enum Kind { CLASS, JOB, LEVEL }

    /**
     * One of them.
     *
     * @param names   for a class: one of these. For a job: the only one
     * @param negated it must not be true
     */
    public record Need(Kind kind, List<String> names, int level, boolean negated) {
        public Need opposite() { return new Need(kind, names, level, !negated); }

        /** @param player null if there's no player at all */
        public boolean isMet(@Nullable ServerPlayer player) {
            RolesLink.Source source = RolesLink.source;
            if (source == null || !(switch (kind) {
                case CLASS -> source.hasClasses();
                case JOB -> source.hasJobs();
                case LEVEL -> source.hasLevels();
            })) return true;
            return negated != (player != null && switch (kind) {
                case CLASS -> names.stream().anyMatch(name -> source.isClass(player, name));
                case JOB -> source.jobLevel(player, names.getFirst()) >= level;
                case LEVEL -> source.magicLevel(player) >= level;
            });
        }

        /** "Fire Mage or Cleric", "Smith level 10". */
        public String text() {
            RolesLink.Source source = RolesLink.source;
            if (kind == Kind.LEVEL) return (negated ? "Magic below level " : "Magic level ") + level;
            if (kind == Kind.JOB) return nameIn(source == null ? Map.of() : source.jobs(), names.getFirst()) + (negated ? " below level " : " level ") + level;
            if (names.contains("any")) return negated ? "no class" : "a class";
            Map<String, String> classes = source == null ? Map.of() : source.classes();
            return (negated ? "not " : "") + names.stream().map(name -> nameIn(classes, name)).collect(Collectors.joining(" or "));
        }

        private static String nameIn(Map<String, String> names, String id) { return names.getOrDefault(id, id); }
    }

    public boolean isEmpty() { return all.isEmpty(); }

    public boolean areMet(@Nullable ServerPlayer player) { return all.stream().allMatch(need -> need.isMet(player)); }

    /** "Needs Smith level 10, Magic level 5": only what this player is missing. Null if nothing is. */
    @Nullable
    public String missing(@Nullable ServerPlayer player) {
        return areMet(player) ? null : "Needs " + all.stream().filter(need -> !need.isMet(player)).map(Need::text).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------------ reading

    /** Reads the {@code needs} option of something. Problems are noted. */
    public static Needs parse(ConfigNode parent) {
        ConfigNode node = parent.get("needs");
        if (node == null) return NONE;
        if (!node.isMap()) {
            node.error("this is written like { class: fire_mage } or { job-level: { smith: 10 } }");
            return NONE;
        }
        List<Need> all = new ArrayList<>(read(node));
        ConfigNode not = node.get("not");
        if (not != null) {
            if (!not.isMap()) not.error("this is written like { class: fire_mage }");
            read(not).forEach(need -> all.add(need.opposite()));
            not.finish();
        }
        node.finish();
        return all.isEmpty() ? NONE : new Needs(List.copyOf(all));
    }

    /** Only the options about classes, jobs and levels. The node can have others too. */
    public static List<Need> read(ConfigNode node) {
        List<Need> found = new ArrayList<>();
        List<String> classes = new ArrayList<>();
        for (ConfigNode each : node.items("class")) {
            String name = each.asText();
            if (name == null) continue;
            classes.add(name);
            checkName(each, name, "class");
        }
        if (!classes.isEmpty()) found.add(new Need(Kind.CLASS, List.copyOf(classes), 0, false));
        ConfigNode jobs = node.get("job-level");
        if (jobs != null) {
            if (!jobs.isMap()) jobs.error("this is written like { smith: 10 }");
            for (String job : jobs.keys()) {
                found.add(new Need(Kind.JOB, List.of(job), jobs.integer(job, 1, 1, 100000), false));
                checkName(jobs.get(job), job, "job");
            }
        }
        if (node.has("magic-level")) found.add(new Need(Kind.LEVEL, List.of(), node.integer("magic-level", 1, 1, 100000), false));
        if (RolesLink.source == null) {
            for (String option : OPTIONS) if (node.has(option)) node.get(option).warn("'" + option + "' needs Spellwright 0.1.0-beta.10 or newer. Without it, this isn't checked");
        }
        return found;
    }

    private static void checkName(ConfigNode at, String name, String what) {
        RolesLink.Source source = RolesLink.source;
        if (source == null || what.equals("class") && (name.equals("any") || !source.hasClasses()) || what.equals("job") && !source.hasJobs()) return;
        Map<String, String> names = what.equals("class") ? source.classes() : source.jobs();
        if (!names.containsKey(name)) at.warn("Spellwright has no " + what + " called '" + name + "'." + Suggest.closest(name, names.keySet()));
    }
}
