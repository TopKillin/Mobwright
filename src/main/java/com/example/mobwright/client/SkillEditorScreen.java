package com.example.mobwright.client;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.link.MagicSpellsLink;
import com.example.mobwright.mob.MobDraft;
import com.example.mobwright.skill.SkillParts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.yaml.snakeyaml.error.YAMLException;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One skill of a mob: when it happens, if, who it affects, and what it does. Every part is chosen from a list that says
 * what it is. The changes go straight into the mob editor's draft, which saves them.
 */
final class SkillEditorScreen extends Screen {
    private static final int TOP = 32;
    private static final int ROW = 22;
    private static final int LABEL_COLOR = 0xFFC8C8D0;
    private static final int TEXT = 0xFFE0E0E0;
    private static final String SAME = "(the skill's)";

    private record Label(String text, int x, int y) {}

    private final EditorScreen<?> back;
    private final Map<String, Object> skill;
    /** What's in the skills folder, and what each does. */
    private final Map<String, String> shared;
    private final List<Label> labels = new ArrayList<>();
    private boolean onDo;
    private int firstRow;

    SkillEditorScreen(EditorScreen<?> back, Map<String, Object> skill, Map<String, String> shared) {
        super(Component.literal("Skill"));
        this.back = back;
        this.skill = skill;
        this.shared = shared;
        // A new skill has nothing to do yet, so that's where to start.
        this.onDo = steps().isEmpty();
    }

    private List<Object> steps() { return MobDraft.listOf(skill, "do"); }

    // ------------------------------------------------------------------ building the screen

    @Override
    protected void init() {
        labels.clear();
        int half = (width - 16) / 2;
        tab("When, if and who", 8, half, false);
        tab("What it does (" + steps().size() + ")", 8 + half, width - 16 - half, true);
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .tooltip(Tooltip.create(Component.literal("Back to the editor. Press Save there to keep your changes")))
                .bounds(width - 66, height - 26, 58, 20).build());
        if (onDo) initDo();
        else initWhen();
    }

    private void tab(String text, int x, int w, boolean doTab) {
        Button button = addRenderableWidget(Button.builder(Component.literal(text), pressed -> {
            onDo = doTab;
            firstRow = 0;
            rebuildWidgets();
        }).bounds(x, 6, w - 2, 20).build());
        button.active = onDo != doTab;
    }

    private void initWhen() {
        int x = 8;
        int labelWidth = 70;
        int w = width - 16 - labelWidth;
        int fieldX = x + labelWidth;

        String when = text(skill.get("when"));
        label("When", x, TOP + 6);
        pickButton(fieldX, TOP, w / 2 - 2, when, hint(SkillParts.WHEN, when), "When should it happen?", back.whens(), chosen -> {
            skill.remove("every");
            skill.remove("signal");
            skill.put("when", chosen);
            String extra = SkillParts.WHEN.get(chosen).value();
            if (!extra.isEmpty()) skill.put(chosen.equals("timer") ? "every" : "signal", extra);
        });
        if (when.equals("timer") || when.equals("signal")) {
            String key = when.equals("timer") ? "every" : "signal";
            label(when.equals("timer") ? "seconds:" : "name:", fieldX + w / 2 + 2, TOP + 6);
            textBox(fieldX + w / 2 + 50, TOP, w - w / 2 - 50, text(skill.get(key)),
                    when.equals("timer") ? "How many seconds between two times" : "The name of the signal it waits for",
                    value -> put(skill, key, value));
        }

        label("Once", x, TOP + ROW + 6);
        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("Only once in its life"), Component.literal("Every time"))
                .withInitialValue(isYes(skill.get("once"))).displayOnlyValue()
                .create(fieldX, TOP + ROW, w / 2 - 2, 20, Component.literal("Once"), (button, value) -> put(skill, "once", value ? "true" : "")));
        label("cooldown:", fieldX + w / 2 + 2, TOP + ROW + 6);
        textBox(fieldX + w / 2 + 50, TOP + ROW, w - w / 2 - 50, text(skill.get("cooldown")),
                "Seconds before it can happen again", value -> put(skill, "cooldown", value)).setHint(grey("0"));

        label("Target", x, TOP + 2 * ROW + 6);
        targetField(fieldX, TOP + 2 * ROW, w, skill.get("target"), "nobody", value -> {
            if (value == null) skill.remove("target");
            else skill.put("target", value);
        });

        // The conditions.
        int headerY = TOP + 3 * ROW + 4;
        smallButton("Add condition", fieldX, headerY, 90, "Something that has to be true", () -> choose("Only if...", SkillParts.IF, name -> {
            MobDraft.conditionsOf(skill).put(name, YamlText.readFlow(SkillParts.IF.get(name).value()));
            firstRow = Integer.MAX_VALUE;
        }));
        Map<String, Object> conditions = skill.get("if") instanceof Map<?, ?> ? MobDraft.conditionsOf(skill) : new LinkedHashMap<>();
        List<String> names = new ArrayList<>(conditions.keySet());
        label(names.isEmpty() ? "If  (always)" : "If  (all)", x, headerY + 6);
        boolean scrolls = list(headerY + ROW + 2, names.size(), (i, y) -> {
            String name = names.get(i);
            pickButton(fieldX, y, 130, name, hint(SkillParts.IF, name), "Only if...", SkillParts.IF, chosen -> {
                if (chosen.equals(name)) return;
                Map<String, Object> renamed = new LinkedHashMap<>();
                conditions.forEach((key, value) -> renamed.put(key.equals(name) ? chosen : key, key.equals(name) ? YamlText.readFlow(SkillParts.IF.get(chosen).value()) : value));
                conditions.clear();
                conditions.putAll(renamed);
            });
            Map<String, String> known = name.equals("class") ? NeedsScreen.classes : name.equals("job-level") ? NeedsScreen.jobs : Map.of();
            int button = known.isEmpty() ? 0 : 20;
            if (button > 0) smallButton("v", fieldX + w - 20 - 20, y, 18, "Choose one", () -> NeedsScreen.choose(this, name, conditions));
            flowBox(fieldX + 132, y, w - 132 - 20 - button, conditions.get(name), hint(SkillParts.IF, name), value -> conditions.put(name, value == null ? "" : value));
            smallButton("x", x + width - 16 - 18, y, 18, "Remove this condition", () -> {
                conditions.remove(name);
                if (conditions.isEmpty()) skill.remove("if");
            });
        });
        if (scrolls) label("scroll for more", fieldX + 96, headerY + 6);
    }

    private void initDo() {
        int x = 8;
        int w = width - 16;
        List<Object> steps = steps();
        smallButton("Add action", x, TOP, 80, "Something it does", () -> choose("Add an action", SkillParts.ACTIONS, this::addStep));
        smallButton("Use a shared skill", x + 82, TOP, 110, shared.isEmpty() ? "There are no skills in config/mobwright/skills yet"
                : "A skill from config/mobwright/skills", () -> chooseShared(id -> addStep("skill", id)));
        if (!SpellForge.spells.isEmpty()) smallButton("Cast a spell", x + 194, TOP, 80, "One from Spellwright, also your own from the Spell Forge", () -> addStep("cast-spell"));
        int actionWidth = 96;
        int targetWidth = Math.min(130, w / 4);
        int valueX = x + 20 + actionWidth + 2;
        int targetX = x + w - 20 - targetWidth;
        int valueWidth = targetX - 2 - valueX;
        int headerY = TOP + ROW + 2;
        label("Does, from top to bottom", x, headerY + 2);
        label("To", targetX, headerY + 2);
        boolean scrolls = list(headerY + 14, steps.size(), (i, y) -> {
            Object step = steps.get(i);
            String name = SkillParts.actionOf(step);
            Map<String, Object> line = step instanceof Map<?, ?> ? MobDraft.mapOf(steps, i) : null;
            smallButton("^", x, y, 18, "Earlier", () -> Collections.swap(steps, i, i - 1)).active = i > 0;
            pickButton(x + 20, y, actionWidth, name, hint(SkillParts.ACTIONS, name), "Add an action", SkillParts.ACTIONS, chosen -> {
                if (chosen.equals(name)) return;
                Map<String, Object> changed = new LinkedHashMap<>();
                changed.put(chosen, SkillParts.ACTIONS.get(chosen).value().isEmpty() ? "" : YamlText.readFlow(SkillParts.ACTIONS.get(chosen).value()));
                if (line != null && line.containsKey("target") && !chosen.equals("wait")) changed.put("target", line.get("target"));
                steps.set(i, changed);
            });
            if (line == null) {
                label("(see file)", valueX + 4, y + 6);
            } else if (name.equals("skill") && !shared.isEmpty()) {
                smallButton(text(line.get(name)).isEmpty() ? "Choose..." : text(line.get(name)), valueX, y, valueWidth,
                        shared.getOrDefault(text(line.get(name)), "Choose a skill from config/mobwright/skills"), () -> chooseShared(id -> line.put("skill", id)));
            } else {
                int buttons = 0;
                if (name.equals("cast-spell") && (SpellForge.isAvailable() || !SpellForge.spells.isEmpty())) {
                    String spell = spellOf(line.get(name));
                    if (SpellForge.isAvailable() && SpellForge.spells.getOrDefault(spell, "").startsWith(MagicSpellsLink.FORGED)) {
                        buttons = 34;
                        smallButton("Edit", valueX + valueWidth - 20 - 32, y, 32, "Change this spell in the Spell Forge", () -> SpellForge.open(this, spell));
                    }
                    buttons += 20;
                    smallButton("v", valueX + valueWidth - 18, y, 18, "Choose a spell", () -> chooseSpell(line));
                } else if (name.equals("projectile") || name.equals("show-model")) {
                    buttons = 20;
                    smallButton("v", valueX + valueWidth - 18, y, 18, "Choose a Blockbench model for it", () -> chooseModel(name, line));
                }
                flowBox(valueX, y, valueWidth - buttons, line.get(name), hint(SkillParts.ACTIONS, name)
                        + ". Put quotes around text with & or a comma in it", value -> line.put(name, value == null ? "" : value));
            }
            if (line != null && !name.equals("wait")) {
                targetField(targetX, y, targetWidth, line.get("target"), SAME, value -> {
                    if (value == null) line.remove("target");
                    else line.put("target", value);
                });
            }
            smallButton("x", x + w - 18, y, 18, "Remove this line", () -> steps.remove(i));
        });
        if (steps.isEmpty()) label("It doesn't do anything yet. Add an action, or use a shared skill.", x, headerY + 24);
        if (scrolls) label("scroll for more", x + 140, headerY + 2);
    }

    private void addStep(String name) {
        String value = SkillParts.ACTIONS.get(name).value();
        if (name.equals("skill")) chooseShared(id -> addStep("skill", id));
        else if (name.equals("cast-spell") && !SpellForge.spells.isEmpty()) {
            addStep(name, "");
            chooseSpell(MobDraft.mapOf(steps(), steps().size() - 1));
        }
        else addStep(name, value.isEmpty() ? "" : YamlText.readFlow(value));
    }

    private void addStep(String name, Object value) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(name, value);
        steps().add(step);
        firstRow = Integer.MAX_VALUE;
    }

    private void chooseShared(Consumer<String> onChoose) {
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        shared.forEach((id, text) -> hints.put(id, new MobDraft.Hint("", text)));
        if (!hints.isEmpty()) minecraft.setScreen(new HintPickerScreen(this, "Use a shared skill", hints, onChoose));
    }

    /** Keeps the power, if there is one. */
    private void chooseSpell(Map<String, Object> line) {
        SpellForge.choose(this, chosen -> {
            if (line.get("cast-spell") instanceof Map<?, ?>) setOption(line, "cast-spell", "spell", "spell", chosen);
            else line.put("cast-spell", chosen);
        });
    }

    private static String spellOf(@Nullable Object value) { return text(value instanceof Map<?, ?> map ? map.get("spell") : value); }

    private void chooseModel(String action, Map<String, Object> line) {
        String none = "(no model)";
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        hints.put(none, new MobDraft.Hint("", "Only particles, or the item"));
        EditorScreen.files("geo", ".geo.json").forEach(model -> hints.put(model, new MobDraft.Hint("", "From config/mobwright/models")));
        minecraft.setScreen(new HintPickerScreen(this, "Which model?", hints, chosen -> {
            setOption(line, action, action.equals("projectile") ? "particle" : "model", "model", chosen.equals(none) ? null : chosen);
            if (!chosen.equals(none)) MobDraft.mapIn(line, action).remove("item");
        }));
    }

    /** Changes one option of an action, also if it was written in the short way, like {@code projectile: flame}. */
    private static void setOption(Map<String, Object> line, String action, String mainOption, String key, @Nullable String value) {
        if (!(line.get(action) instanceof Map<?, ?>)) {
            Map<String, Object> options = new LinkedHashMap<>();
            if (!text(line.get(action)).isEmpty()) options.put(mainOption, line.get(action));
            line.put(action, options);
        }
        Map<String, Object> options = MobDraft.mapIn(line, action);
        if (value == null) options.remove(key);
        else options.put(key, value);
    }

    /** The list of spells changed. */
    void refresh() { rebuildWidgets(); }

    // ------------------------------------------------------------------ parts of rows

    /** A box with the target, and a button to choose another one. */
    private void targetField(int x, int y, int w, @Nullable Object target, String none, Consumer<Object> onChange) {
        String name = SkillParts.targetName(target);
        Map<String, SkillParts.Part> choices = new LinkedHashMap<>();
        choices.put(none, new SkillParts.Part(none.equals(SAME) ? "Who the skill's target is" : "Every action says for itself, or it's the mob", ""));
        choices.putAll(SkillParts.TARGETS);
        EditBox box = flowBox(x, y, w - 20, target, target == null ? none : hint(SkillParts.TARGETS, name)
                + ". Add limit: 1 and pick: random, nearest, farthest or weakest to choose some", onChange);
        if (target == null) box.setHint(grey(none));
        smallButton("v", x + w - 18, y, 18, "Choose who", () -> choose("Who?", choices, chosen -> onChange.accept(chosen.equals(none) ? null : SkillParts.newTarget(chosen))));
    }

    /** A box for a value as it's written in the file. It turns red while it can't be read, and then nothing changes. */
    private EditBox flowBox(int x, int y, int w, @Nullable Object value, String hint, Consumer<Object> onChange) {
        return readAsValue(textBox(x, y, w, YamlText.flow(value), hint, text -> {}), onChange);
    }

    static EditBox readAsValue(EditBox box, Consumer<Object> onChange) {
        box.setResponder(text -> {
            try {
                onChange.accept(YamlText.readFlow(text));
                box.setTextColor(TEXT);
            } catch (YAMLException | ClassCastException e) {
                box.setTextColor(EditorScreen.BAD);
            }
        });
        return box;
    }

    private EditBox textBox(int x, int y, int w, String value, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(font, x + 1, y + 1, w - 2, 18, Component.literal(hint));
        box.setMaxLength(2000);
        box.setValue(value);
        box.moveCursorToStart(false);
        box.setResponder(onChange);
        box.setTooltip(Tooltip.create(Component.literal(hint)));
        return addRenderableWidget(box);
    }

    /** Shows a name. Clicking it opens the list to choose another. */
    private void pickButton(int x, int y, int w, String name, String hint, String title, Map<String, SkillParts.Part> parts, Consumer<String> onChoose) {
        smallButton(name.isEmpty() ? "Choose..." : name, x, y, w, hint + ". Click to choose another", () -> choose(title, parts, onChoose));
    }

    private void choose(String title, Map<String, SkillParts.Part> parts, Consumer<String> onChoose) {
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        parts.forEach((name, part) -> hints.put(name, new MobDraft.Hint(part.value(), part.text())));
        minecraft.setScreen(new HintPickerScreen(this, title, hints, onChoose));
    }

    /** The screen is made again afterwards, so it shows the change. */
    private Button smallButton(String text, int x, int y, int w, String hint, Runnable onPress) {
        return addRenderableWidget(Button.builder(Component.literal(text), pressed -> {
            onPress.run();
            rebuildWidgets();
        }).tooltip(Tooltip.create(Component.literal(hint))).bounds(x, y, w, 20).build());
    }

    private interface RowMaker {
        void make(int index, int y);
    }

    private boolean list(int top, int rows, RowMaker maker) {
        int visible = Math.max(1, (height - 30 - top) / ROW);
        firstRow = Mth.clamp(firstRow, 0, Math.max(0, rows - visible));
        for (int i = firstRow; i < Math.min(rows, firstRow + visible); i++) maker.make(i, top + (i - firstRow) * ROW);
        return rows > visible;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        int before = firstRow;
        firstRow = Math.max(0, firstRow - (int) Math.signum(scrollY));
        if (before != firstRow) rebuildWidgets();
        return true;
    }

    private void label(String text, int x, int y) { labels.add(new Label(text, x, y)); }

    private static String hint(Map<String, SkillParts.Part> parts, String name) {
        SkillParts.Part part = parts.get(name);
        return part == null ? "Only in the file" : part.text();
    }

    private static Component grey(String text) { return Component.literal(text).withStyle(ChatFormatting.DARK_GRAY); }

    private static String text(@Nullable Object value) { return value instanceof String text ? text : value == null ? "" : YamlText.flow(value); }

    private static boolean isYes(@Nullable Object value) { return value instanceof String text && List.of("true", "yes", "on").contains(text); }

    private static void put(Map<String, Object> map, String key, String value) {
        if (value.isBlank()) map.remove(key);
        else map.put(key, value);
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        for (Label label : labels) graphics.drawString(font, label.text(), label.x(), label.y(), LABEL_COLOR);
        graphics.drawString(font, font.plainSubstrByWidth(SkillParts.describe(skill), width - 90), 8, height - 20, 0xFF909098);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
