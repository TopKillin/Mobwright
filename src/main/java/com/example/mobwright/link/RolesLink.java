package com.example.mobwright.link;

import com.example.mobwright.MobwrightMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

/**
 * The classes, jobs and magic levels of players, from Spellwright 0.1.0-beta.10 or newer. Like {@link MagicSpellsLink} it finds the
 * other mod's code by name, so nothing breaks without it.
 */
public final class RolesLink {
    /** What we want to know. Tests put their own in place. */
    public interface Source {
        /** False if they are switched off in Spellwright's files. */
        boolean hasClasses();

        boolean hasJobs();

        boolean hasLevels();

        /** Also for a subclass. "any" is every class. */
        boolean isClass(ServerPlayer player, String id);

        int jobLevel(ServerPlayer player, String job);

        int magicLevel(ServerPlayer player);

        /** The ids of all classes and subclasses, and what they are called. */
        Map<String, String> classes();

        Map<String, String> jobs();
    }

    /** Null without Spellwright, or with an older one. */
    @Nullable public static volatile Source source = connect();

    @Nullable
    private static Source connect() {
        if (!ModList.get().isLoaded("magicspells")) return null;
        try {
            return new Spellwright();
        } catch (ReflectiveOperationException | LinkageError e) {
            MobwrightMod.LOGGER.info("This version of Spellwright has no classes and jobs yet");
            return null;
        }
    }

    private static final class Spellwright implements Source {
        private static final String PACKAGE = "com.example.magicspells.progression.";
        private final Method classesOn, isClass, classOf, allClasses, classId, classTitle, jobsOn, jobLevel, allJobs, jobId, jobTitle, levelsOn, magicLevel;

        Spellwright() throws ReflectiveOperationException {
            Class<?> roles = Class.forName(PACKAGE + "Roles"), role = Class.forName(PACKAGE + "Roles$Role");
            Class<?> jobs = Class.forName(PACKAGE + "Jobs"), job = Class.forName(PACKAGE + "Jobs$Job");
            Class<?> levels = Class.forName(PACKAGE + "Progression");
            classesOn = roles.getMethod("enabled");
            isClass = roles.getMethod("is", ServerPlayer.class, String.class);
            classOf = roles.getMethod("classOf", ServerPlayer.class);
            allClasses = roles.getMethod("all");
            classId = role.getMethod("id");
            classTitle = role.getMethod("title");
            jobsOn = jobs.getMethod("enabled");
            jobLevel = jobs.getMethod("level", ServerPlayer.class, String.class);
            allJobs = jobs.getMethod("all");
            jobId = job.getMethod("id");
            jobTitle = job.getMethod("title");
            levelsOn = levels.getMethod("enabled");
            magicLevel = levels.getMethod("level", ServerPlayer.class);
        }

        @Override public boolean hasClasses() { return (boolean) call(classesOn, null); }
        @Override public boolean hasJobs() { return (boolean) call(jobsOn, null); }
        @Override public boolean hasLevels() { return (boolean) call(levelsOn, null); }
        @Override public boolean isClass(ServerPlayer player, String id) { return id.equals("any") ? call(classOf, null, player) != null : (boolean) call(isClass, null, player, id); }
        @Override public int jobLevel(ServerPlayer player, String job) { return (int) call(jobLevel, null, player, job); }
        @Override public int magicLevel(ServerPlayer player) { return (int) call(magicLevel, null, player); }
        @Override public Map<String, String> classes() { return names(allClasses, classId, classTitle); }
        @Override public Map<String, String> jobs() { return names(allJobs, jobId, jobTitle); }

        private static Map<String, String> names(Method all, Method id, Method title) {
            Map<String, String> names = new TreeMap<>();
            for (Object each : (Collection<?>) call(all, null)) names.put((String) call(id, each), (String) call(title, each));
            return names;
        }

        private static Object call(Method method, @Nullable Object on, Object... arguments) {
            try {
                return method.invoke(on, arguments);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Spellwright had a problem in " + method.getName(), e);
            }
        }
    }

    private RolesLink() {}
}
