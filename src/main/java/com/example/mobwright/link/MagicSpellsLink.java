package com.example.mobwright.link;

import com.example.mobwright.MobwrightMod;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Lets mobs cast spells from the Spellwright mod, if it's installed.
 *
 * This looks up the other mod's code by name while the game runs ("reflection") instead of importing it. That way
 * Mobwright can be built and played without Spellwright. If that mod renames one of the things used here, the link
 * switches itself off and says so in the log.
 */
public final class MagicSpellsLink {
    private static final String PACKAGE = "com.example.magicspells.spell.";
    /** How the description of a spell from the Spell Forge starts. */
    public static final String FORGED = "Forged: ";

    /** Null if Spellwright isn't installed or isn't a version we understand. */
    @Nullable private static final MagicSpellsLink INSTANCE = connect();

    private final Method findSpell;
    private final Method allSpells;
    private final Method internalName;
    private final Method displayName;
    private final Method description;
    private final Method isHelper;
    /** Null in versions without the Spell Forge. */
    @Nullable private final Class<?> forgedSpell;
    private final Method heldCastSettings;
    private final Method heldCastMode;
    private final Constructor<?> newSubspell;
    private final Method processSubspell;
    private final Method castSubspell;
    private final Class<?> instantSpell;
    private final Class<?> targetedSpell;
    private final Constructor<?> newSpellData;
    /** Null in versions without it. */
    @Nullable private final Method fillIn;

    private MagicSpellsLink() throws ReflectiveOperationException {
        Class<?> manager = Class.forName(PACKAGE + "SpellManager");
        Class<?> spell = Class.forName(PACKAGE + "Spell");
        Class<?> subspell = Class.forName(PACKAGE + "Subspell");
        Class<?> data = Class.forName(PACKAGE + "SpellData");
        findSpell = manager.getMethod("find", String.class);
        allSpells = manager.getMethod("all");
        internalName = spell.getMethod("getInternalName");
        displayName = spell.getMethod("getName");
        description = spell.getMethod("getDescription");
        isHelper = spell.getMethod("isHelperSpell");
        forgedSpell = findForged();
        heldCastSettings = spell.getMethod("getHeldCastSettings");
        heldCastMode = heldCastSettings.getReturnType().getMethod("mode");
        newSubspell = subspell.getConstructor(String.class);
        processSubspell = subspell.getMethod("process");
        castSubspell = subspell.getMethod("subcast", data, boolean.class);
        instantSpell = Class.forName(PACKAGE + "InstantSpell");
        targetedSpell = Class.forName(PACKAGE + "TargetedSpell");
        newSpellData = data.getConstructor(LivingEntity.class, LivingEntity.class, float.class);
        fillIn = findFillIn(data);
    }

    @Nullable
    private static Method findFillIn(Class<?> data) {
        try {
            return Class.forName("com.example.magicspells.variables.Placeholders").getMethod("replace", String.class, data, LivingEntity.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    @Nullable
    private static Class<?> findForged() {
        try {
            return Class.forName("com.example.magicspells.forge.ForgeSpell");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    @Nullable
    private static MagicSpellsLink connect() {
        if (!ModList.get().isLoaded("magicspells")) return null;
        try {
            MagicSpellsLink link = new MagicSpellsLink();
            MobwrightMod.LOGGER.info("Found Spellwright: mobs can use cast-spell");
            return link;
        } catch (ReflectiveOperationException | LinkageError e) {
            MobwrightMod.LOGGER.error("Spellwright is installed, but this version doesn't work with cast-spell", e);
            return null;
        }
    }

    public static boolean isAvailable() { return INSTANCE != null; }

    public static boolean hasSpell(String name) {
        return INSTANCE != null && call(INSTANCE.findSpell, null, name) != null;
    }

    public static List<String> spellNames() {
        List<String> names = new ArrayList<>();
        if (INSTANCE != null) {
            for (Object spell : (Collection<?>) call(INSTANCE.allSpells, null)) names.add((String) call(INSTANCE.internalName, spell));
        }
        return names;
    }

    /** What to choose from in the skill editor: the name of each spell and what it is. Those from the Spell Forge come first. */
    public static Map<String, String> choices() {
        Map<String, String> choices = new LinkedHashMap<>();
        if (INSTANCE == null) return choices;
        List<Object> spells = new ArrayList<>((Collection<?>) call(INSTANCE.allSpells, null));
        spells.removeIf(spell -> (boolean) call(INSTANCE.isHelper, spell)); // parts of other spells
        spells.sort(Comparator.comparing((Object spell) -> !isForged(spell)).thenComparing(spell -> (String) call(INSTANCE.internalName, spell)));
        for (Object spell : spells) {
            String about = (String) call(INSTANCE.description, spell);
            String text = (isForged(spell) ? FORGED : "") + call(INSTANCE.displayName, spell) + (about == null || about.isBlank() ? "" : " - " + about);
            choices.put((String) call(INSTANCE.internalName, spell), text.replaceAll("[&§][0-9a-fk-orA-FK-OR]", ""));
        }
        return choices;
    }

    private static boolean isForged(Object spell) { return INSTANCE.forgedSpell != null && INSTANCE.forgedSpell.isInstance(spell); }

    /** Does nothing if Spellwright or the spell isn't there. It costs no mana, and the spell's own cooldown doesn't count. */
    public static void cast(LivingEntity caster, LivingEntity target, String spellName, float power) {
        Object spell = INSTANCE == null ? null : call(INSTANCE.findSpell, null, spellName);
        if (spell == null) return;
        // Projectiles and beams fly where the caster looks.
        if (target != caster) caster.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());

        // "full" also shows the spell's messages and lets other spells react to it. Spells that are charged by holding
        // a button have to be "partial", because a mob never lets go of the button.
        boolean held = !call(INSTANCE.heldCastMode, call(INSTANCE.heldCastSettings, spell)).toString().equals("INSTANT");
        String options = "mode=" + (held ? "partial" : "full");
        // "Instant" spells go where the caster looks, or happen around the caster. If they were given a target as well,
        // an arrow would appear at its feet instead of being shot, and some missiles would hit the ground in front of it.
        // (In Spellwright's code a "targeted" spell is a kind of instant spell, but those do need the target.)
        if (INSTANCE.instantSpell.isInstance(spell) && !INSTANCE.targetedSpell.isInstance(spell)) options += ";targeting=none";
        try {
            Object subspell = INSTANCE.newSubspell.newInstance(spellName + "(" + options + ")");
            if (!(boolean) call(INSTANCE.processSubspell, subspell)) return;
            Object data = INSTANCE.newSpellData.newInstance(caster, target, power);
            // true: the mob file chose this target, so the spell's own can-target list doesn't matter.
            call(INSTANCE.castSubspell, subspell, data, true);
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Couldn't cast " + spellName, e);
        }
    }

    /** Lets Spellwright fill in a code like {@code %player:mana%}. Without it, or with an older version, the code stays as it is. */
    public static String fill(String code, @Nullable LivingEntity player, @Nullable LivingEntity caster, @Nullable LivingEntity target) {
        if (INSTANCE == null || INSTANCE.fillIn == null) return code;
        try {
            return (String) call(INSTANCE.fillIn, null, code, INSTANCE.newSpellData.newInstance(caster, target, 1f), player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Method method, @Nullable Object on, Object... arguments) {
        try {
            return method.invoke(on, arguments);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Spellwright had a problem in " + method.getName(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
