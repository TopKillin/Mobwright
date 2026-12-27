package com.example.mobwright.client;

import com.example.mobwright.mob.BossBar;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.MobDraft;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.skill.SkillParts;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The mob editor: everything about a mob except its skills, which are only listed. */
final class MobEditorScreen extends EditorScreen<MobDraft> {
    private static final List<String> TABS = List.of("Look", "Stats", "Gear", "Goals", "Targets", "Drops", "Boss", "Senses", "Skills");

    private final String file;
    private final List<String> factions;
    private final Map<String, String> sharedSkills;

    MobEditorScreen(EditorPayloads.Open payload, ClientLevel level, @Nullable ManagerScreen back) {
        super(payload, new MobDraft(payload.id(), payload.yaml()), level, back);
        this.file = payload.file();
        this.factions = payload.factions();
        this.sharedSkills = payload.skills();
    }

    @Override
    protected List<String> tabs() { return TABS; }

    @Override
    protected void initTab() {
        switch (TABS.get(tab)) {
            case "Look" -> initLook();
            case "Stats" -> initStats();
            case "Gear" -> {
                gearRows();
                textRow(6, "Drop chance", "equipment-drop-chance", "0%", "How often it drops what it wears, like 10%");
            }
            case "Goals" -> behaviour(0, "goals", "goal", "It does what a normal " + baseName() + " does.", MobDraft.GOAL_HINTS);
            case "Targets" -> {
                choiceRow(0, "Faction", "faction", "None", factions, "Whose side it's on. Factions are files in config/mobwright/factions");
                flagRow(1, "Threat", "threat", false, "Fights whoever did the most damage to it, instead of the last one who hit it");
                behaviour(2, "targets", "target", "It attacks who a normal " + baseName() + " attacks.", MobDraft.TARGET_HINTS);
            }
            case "Drops" -> initDrops();
            case "Boss" -> initBossBar();
            case "Senses" -> initSenses();
            default -> initSkills();
        }
    }

    private String baseName() { return MobPickerScreen.nameOf(draft.text("base")); }

    private void initLook() {
        mobRow(0, "Base", "base", null, "The normal mob it's made from, also from other mods. The ones already in the world keep their old base");
        textRow(1, "Name", "name", "None", "Use & codes for colors, like &6Gold");
        flagRow(2, "Name shows", "show-name", true, "No: you only see the name when you look right at it");
        choiceRow(3, "Model", "model", "None (like its base)", files("geo", ".geo.json"), "Blockbench models from config/mobwright/models");
        textRow(4, "Size", "scale", "1", "1 is normal, 2 is twice as big");
        flagRow(5, "Baby", "baby", false, "Only for mobs that have babies");
        flagRow(6, "Glowing", "glowing", false, "You can see it through walls");
        flagRow(7, "Silent", "silent", false, "It makes no sounds of its own");
        newFilesButton();
    }

    private void initStats() {
        statRow(0, "Health", "health", "2 is one heart. A player has 20");
        statRow(1, "Damage", "damage", "Per hit. A weapon in its hand adds its own damage");
        statRow(2, "Armor", "armor", "Full iron armor is 15, diamond is 20");
        statRow(3, "Speed", "speed", "A zombie has 0.23. Small changes make a big difference");
        statRow(4, "Stands firm", "knockback-resistance", "0: flies away when it's hit. 1: doesn't budge");
        statRow(5, "Sees far", "follow-range", "How many blocks away it can notice someone");
        flagRow(6, "Fire-proof", "fire-proof", false, "Also keeps it from burning in daylight");
        flagRow(7, "Can despawn", "despawn", true, "Yes: the game may remove it when all players are far away");
    }

    /** Shows what the normal mob has while the box is empty. */
    private void statRow(int row, String label, String key, String hint) {
        EntityType<?> base = typeOf(draft.text("base"));
        textRow(row, label, key, base == null ? "" : MobDefinition.normalText(base, key), hint);
    }

    /** The goals or the targets. */
    private void behaviour(int row, String key, String one, String normally, Map<String, MobDraft.Hint> hints) {
        int x = formX();
        int w = formWidth();
        int top = TOP + row * ROW;
        List<Object> items = draft.behaviour(key);
        if (items == null) {
            label(normally, x, top + 6);
            smallButton("Change it", x, top + ROW, 80, "Starts a list you can add to. Nothing it does now is lost", true, () -> {
                draft.startBehaviour(key);
                rebuildWidgets();
            });
            return;
        }
        smallButton("Add a " + one, x + w - 172, top, 80, "Shows everything there is, and what it does", true, () -> choose(one, hints, name -> {
            items.add(name);
            firstRow = Integer.MAX_VALUE;
        }));
        smallButton("Back to normal", x + w - 90, top, 90, "Throws this list away", true, () -> {
            draft.removeBehaviour(key);
            rebuildWidgets();
        });
        boolean scrolls = list(top + ROW + 2, items.size(), (i, y) -> {
            String name = MobDraft.nameOf(items.get(i));
            String option = MobDraft.optionOf(items.get(i));
            MobDraft.Hint hint = hints.getOrDefault(name, new MobDraft.Hint("", "Click to choose something else"));
            smallButton("^", x, y, 18, "More important", i > 0, () -> {
                Collections.swap(items, i, i - 1);
                rebuildWidgets();
            });
            smallButton(name, x + 20, y, 106, hint.text(), true, () -> choose(one, hints, chosen -> {
                if (!chosen.equals(name)) items.set(i, chosen);
            }));
            if (option == null || !hint.option().isEmpty() || !option.isEmpty()) {
                EditBox box = textBox(x + 128, y, w - 148, option == null ? "(see file)" : option, 300,
                        option == null ? "This one has more options. Change them in the file" : hint.option(),
                        option == null ? value -> {} : value -> MobDraft.setOption(items, i, value));
                box.setEditable(option != null);
                box.setHint(Component.literal(hint.option()).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            }
            smallButton("x", x + w - 18, y, 18, "Remove it from the list", true, () -> {
                items.remove(i);
                rebuildWidgets();
            });
        });
        if (w > 290) label(scrolls ? "Scroll for more" : "Most important first", x, top + 6);
    }

    private void choose(String one, Map<String, MobDraft.Hint> hints, java.util.function.Consumer<String> onChoose) {
        minecraft.setScreen(new HintPickerScreen(this, "Choose a " + one, hints, onChoose));
    }

    private void initDrops() {
        textRow(0, "XP", "xp", "Like a normal " + baseName(), "How much experience it gives, like 10 or 5-15");
        choice(1, "For", draft.text("drops-for"), "anyone", List.of("each-player"),
                "anyone: the drops fall on the ground once. each-player: everyone who fought it gets their own", draft::setDropsFor);
        boolean normally = draft.drops().isEmpty();
        flag(2, "Normal drops", draft.flag("keep-normal-drops", normally), "Whether it also drops what a normal " + baseName() + " drops",
                value -> draft.setText("keep-normal-drops", Boolean.toString(value)));

        List<Object> drops = draft.drops();
        String chanceKey = draft.picksDrops() ? "weight" : "chance";
        int x = formX();
        int w = formWidth();
        int small = 46;
        int itemWidth = w - 42 - 2 * (small + 2) - 20;
        int headerY = TOP + 3 * ROW;
        label("Amount", x + 42 + itemWidth + 2, headerY + 10);
        label(draft.picksDrops() ? "Weight" : "Chance", x + 42 + itemWidth + small + 4, headerY + 10);
        smallButton("Add drop", x, headerY, 60, "Something it can drop", true, () -> {
            draft.addDrop();
            showEnd();
        });
        boolean scrolls = list(headerY + ROW, drops.size(), (i, y) -> {
            Object drop = drops.get(i);
            boolean isTable = !MobDraft.dropText(drop, "table").isEmpty();
            if (!isTable && MobDraft.dropText(drop, "item").isEmpty() && draft.isOtherDrop(i)) {
                label("(something special, see the file)", x + 42, y + 6);
            } else {
                String key = isTable ? "table" : "item";
                smallButton(isTable ? "Table" : "Item", x, y, 40, "Click to switch. A table is a list of drops that more mobs can use, from config/mobwright/drops", true, () -> {
                    draft.setDropText(i, key, "");
                    draft.setDropText(i, isTable ? "item" : "table", isTable ? "emerald" : "treasure");
                    rebuildWidgets();
                });
                textBox(x + 42, y, itemWidth, MobDraft.dropText(drop, key), 1000,
                        isTable ? "The name of a drop table" : "An item, written like in /give, or the id of one of your custom items", value -> draft.setDropText(i, key, value));
                textBox(x + 42 + itemWidth + 2, y, small, MobDraft.dropText(drop, "amount"), 30, "How many, like 2 or 1-3", value -> draft.setDropText(i, "amount", value))
                        .setHint(Component.literal("1").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
                textBox(x + 42 + itemWidth + small + 4, y, small, MobDraft.dropText(drop, chanceKey), 30,
                        draft.picksDrops() ? "2 is picked twice as often as 1" : "How often, like 25%", value -> draft.setDropText(i, chanceKey, value))
                        .setHint(Component.literal(draft.picksDrops() ? "1" : "100%").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            }
            smallButton("x", x + w - 18, y, 18, "Remove this drop", true, () -> {
                draft.removeDrop(i);
                rebuildWidgets();
            });
        });
        if (scrolls) label("scroll for more", x + 66, headerY + 6);
    }

    private void initSenses() {
        flag(0, "Stealth", draft.hasSenses(), "Yes: it has to see or hear players before it attacks them, so they can sneak past", value -> {
            draft.setSenses(value);
            rebuildWidgets();
        });
        if (!draft.hasSenses()) return;
        senseRow(1, "Sees", "sight", "16", "How many blocks away it sees a player in daylight. Less in the dark, sneaking or in tall grass");
        senseRow(2, "Looks", "angle", "120", "How wide it looks, in degrees. 360 sees all around");
        senseRow(3, "Hears", "hearing", "12", "How far it hears a broken block. Steps are quieter, sneaking is silent");
        senseRow(4, "Notices in", "notice", "1.5", "Seconds until it spots someone at the edge of its sight. Closer is faster");
        // loses-sight and sneak-shot are only in the file: more rows would end up under the Save button on a small screen.
        senseRow(5, "Searches", "search", "10", "Seconds it looks for someone it lost before it gives up");
        senseRow(6, "Calls", "alarm", "12", "Friends this many blocks away come when it spots someone. 0 for none");
        senseRow(7, "Sneak attack", "sneak-attack", "2", "Damage times this from someone it hasn't spotted. 1 for no extra");
    }

    private void senseRow(int row, String label, String key, String normally, String hint) {
        textRow(row, label, draft.senseText(key), normally, hint, value -> draft.setSenseText(key, value));
    }

    private void initBossBar() {
        flag(0, "Boss bar", draft.hasBossBar(), "Shows its health at the top of the screen of players nearby", value -> {
            draft.setBossBar(value);
            rebuildWidgets();
        });
        if (!draft.hasBossBar()) return;
        textRow(1, "Title", draft.barText("title"), "Its name", "Text above the bar. Use & codes for colors", value -> draft.setBarText("title", value));
        choice(2, "Color", draft.barText("color"), "red", BossBar.COLORS.stream().filter(color -> !color.equals("red")).toList(),
                "The color of the bar", value -> draft.setBarText("color", value));
        choice(3, "Parts", draft.barText("segments"), "1", List.of("6", "10", "12", "20"), "Into how many parts the bar is split",
                value -> draft.setBarText("segments", value));
        textRow(4, "Range", draft.barText("range"), "32", "How many blocks away players can see it", value -> draft.setBarText("range", value));
        flag(5, "Dark sky", draft.barFlag("darken-sky"), "Makes the sky dark while the bar shows",
                value -> draft.setBarText("darken-sky", value ? "true" : ""));
    }

    private void initSkills() {
        List<Object> skills = draft.skills();
        int x = formX();
        int w = formWidth();
        smallButton("Add skill", x, TOP, 70, "Something it does when something happens", true, () -> {
            Map<String, MobDraft.Hint> hints = new java.util.LinkedHashMap<>();
            SkillParts.WHEN.forEach((name, part) -> hints.put(name, new MobDraft.Hint(part.value(), part.text())));
            minecraft.setScreen(new HintPickerScreen(this, "When should it happen?", hints,
                    when -> minecraft.setScreen(new SkillEditorScreen(this, draft.addSkill(when), sharedSkills))));
        });
        boolean scrolls = list(TOP + ROW + 2, skills.size(), (i, y) -> {
            smallButton("^", x, y, 18, "Goes before the one above it", i > 0, () -> {
                Collections.swap(skills, i, i - 1);
                rebuildWidgets();
            });
            if (skills.get(i) instanceof Map<?, ?>) {
                Map<String, Object> skill = MobDraft.mapOf(skills, i);
                smallButton(font.plainSubstrByWidth(SkillParts.describe(skill), w - 50), x + 20, y, w - 40, "Click to change it", true,
                        () -> minecraft.setScreen(new SkillEditorScreen(this, skill, sharedSkills)));
            } else {
                label("(see file)", x + 24, y + 6);
            }
            smallButton("x", x + w - 18, y, 18, "Remove this skill", true, () -> {
                draft.removeSkill(i);
                rebuildWidgets();
            });
        });
        label(skills.isEmpty() ? "No skills yet" : scrolls ? "Scroll for more" : "Top to bottom", x + 76, TOP + 6);
        label("In " + file, 8, TOP + 4);
    }

    @Override
    protected int belowPreview() {
        return switch (TABS.get(tab)) {
            case "Look" -> 24;
            default -> 0;
        };
    }

    @Override
    protected String disguise() { return draft.text("base"); }

    @Override
    protected void updatePreview() {}
}
