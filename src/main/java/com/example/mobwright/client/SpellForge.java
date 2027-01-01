package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.mob.MobDraft;
import com.example.mobwright.network.EditorPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Goes from the skill editor to the Spell Forge of the Spellwright mod and back.
 * Like {@link com.example.mobwright.link.MagicSpellsLink}, it looks that mod up by name, so we never need it.
 */
final class SpellForge {
    private static final String PACKAGE = "com.example.magicspells.";
    @Nullable private static Constructor<?> request;
    @Nullable private static Field unsaved;

    static {
        if (ModList.get().isLoaded("magicspells")) {
            try {
                unsaved = Class.forName(PACKAGE + "client.forge.ForgeClient").getDeclaredField("unsaved");
                unsaved.setAccessible(true);
                request = Class.forName(PACKAGE + "network.ForgeRequestPayload").getConstructor(String.class, String.class, String.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                MobwrightMod.LOGGER.warn("This version of Spellwright has no Spell Forge that we can open", e);
            }
        }
    }

    /** The spells to choose from, and what each is. Kept up to date by the server. */
    static Map<String, String> spells = Map.of();

    /** Where to go when the Forge closes. */
    @Nullable private static Screen back;
    private static boolean opened;
    private static int waited;

    static boolean isAvailable() { return request != null; }

    private static final String NEW = "Spell Forge...";

    /** Lets the player choose from all spells, or make a new one first. */
    static void choose(Screen from, Consumer<String> onChoose) {
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        if (isAvailable()) hints.put(NEW, new MobDraft.Hint("", "Make a new one. Afterwards it's in this list"));
        spells.forEach((id, text) -> hints.put(id, new MobDraft.Hint("", text)));
        Minecraft.getInstance().setScreen(new HintPickerScreen(from, "Which spell?", hints, chosen -> {
            if (chosen.equals(NEW)) open(from, null);
            else onChoose.accept(chosen);
        }));
    }

    /** @param spell the forged spell to change, or null for a new one. The server decides whether this player may */
    static void open(Screen from, @Nullable String spell) {
        if (!isAvailable()) return;
        back = from;
        opened = false;
        waited = 0;
        try {
            send("open", "");
            // Opening another one would throw away what they were drawing.
            if (spell != null && !unsaved.getBoolean(null)) send("load", spell);
        } catch (ReflectiveOperationException e) {
            MobwrightMod.LOGGER.error("Can't open the Spell Forge", e);
            back = null;
        }
    }

    private static void send(String action, String id) throws ReflectiveOperationException {
        PacketDistributor.sendToServer((CustomPacketPayload) request.newInstance(action, id, ""));
    }

    static void tick(ClientTickEvent.Post event) {
        if (back == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        Screen now = minecraft.screen;
        if (now != null && now.getClass().getName().startsWith(PACKAGE)) {
            opened = true;
        } else if (opened) {
            Screen to = back;
            back = null;
            // Something else can have come up instead, like the death screen.
            if (now != null || minecraft.level == null) return;
            minecraft.setScreen(to);
            PacketDistributor.sendToServer(new EditorPayloads.AskSpells());
        } else if (++waited > 100) {
            back = null; // they may not use it
        }
    }

    static void receive(EditorPayloads.Spells payload) {
        spells = payload.spells();
        if (Minecraft.getInstance().screen instanceof SkillEditorScreen screen) screen.refresh();
        else if (Minecraft.getInstance().screen instanceof EditorScreen<?> screen) screen.refresh();
    }

    static void clear() {
        spells = Map.of();
        NeedsScreen.classes = NeedsScreen.jobs = Map.of();
        back = null;
    }

    private SpellForge() {}
}
