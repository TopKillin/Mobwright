package com.example.mobwright.client;

import com.example.mobwright.config.YamlText;
import com.example.mobwright.editor.Draft;
import com.example.mobwright.mob.MobDraft;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Who sees an answer or a trade, or can hire someone: the {@code needs} option, by Spellwright class, job and magic level. */
final class NeedsScreen extends Screen {
    private static final int ROW = 24, TOP = 40, LABEL_WIDTH = 80;
    private static final String NEEDS = "needs";

    /** What there is in Spellwright, and what it's called. The server sends this with every editor. */
    static Map<String, String> classes = Map.of(), jobs = Map.of();

    private final Screen back;
    /** What has the {@code needs}. */
    private final Map<String, Object> owner;

    private NeedsScreen(Screen back, Map<String, Object> owner) {
        super(Component.literal("Who is it for?"));
        this.back = back;
        this.owner = owner;
    }

    /** Without Spellwright there's nothing to choose, unless the file has something already. */
    static boolean isUseful(Map<String, Object> owner) { return !classes.isEmpty() || !jobs.isEmpty() || owner.containsKey(NEEDS); }

    /** Shows if it's for everyone. Click it to change that. */
    static Button button(Screen back, Map<String, Object> owner, int x, int y, int w) {
        boolean all = !owner.containsKey(NEEDS);
        return Button.builder(Component.literal(all ? "all" : "some"), pressed -> Minecraft.getInstance().setScreen(new NeedsScreen(back, owner)))
                .tooltip(Tooltip.create(Component.literal((all ? "For everyone" : "Only for " + YamlText.flow(owner.get(NEEDS))) + ". Click to choose a class, job level or magic level")))
                .bounds(x, y, w, 20).build();
    }

    /** Lets the player choose a class, or a job that keeps or gets a level, for one option. */
    static void choose(Screen back, String option, Map<String, Object> options) {
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        if (option.equals("class")) hints.put("any", new MobDraft.Hint("", "Everyone who has chosen a class"));
        (option.equals("class") ? classes : jobs).forEach((id, title) -> hints.put(id, new MobDraft.Hint("", title)));
        Minecraft.getInstance().setScreen(new HintPickerScreen(back, option.equals("class") ? "Which class?" : "Which job?", hints, chosen -> {
            if (option.equals("class")) {
                options.put(option, chosen);
                return;
            }
            Object before = options.get(option) instanceof Map<?, ?> map && map.size() == 1 ? map.values().iterator().next() : "10";
            options.put(option, new LinkedHashMap<>(Map.of(chosen, before)));
        }));
    }

    @Override
    protected void init() {
        row(0, "class", "anyone", "A class or subclass of Spellwright. any is every class. Or several: [fire_mage, cleric]", !classes.isEmpty());
        row(1, "job-level", "any level", "At least this level in a job, like smith: 10. Or several: smith: 10, miner: 5", !jobs.isEmpty());
        row(2, "magic-level", "any level", "At least this magic level", false);
        row(3, "not", "nothing", "Not for these, like class: fire_mage", false);
        addRenderableWidget(Button.builder(Component.literal("For everyone"), button -> {
            owner.remove(NEEDS);
            onClose();
        }).bounds(width / 2 - 102, TOP + 4 * ROW + 6, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .tooltip(Tooltip.create(Component.literal("Back to the editor. Press Save there to keep your changes")))
                .bounds(width / 2 + 2, TOP + 4 * ROW + 6, 100, 20).build());
    }

    private int left() { return Math.max(8, width / 2 - 160); }

    private void row(int row, String option, String normally, String hint, boolean choose) {
        int x = left() + LABEL_WIDTH, y = TOP + row * ROW, w = width - 2 * left() - LABEL_WIDTH - (choose ? 20 : 0);
        Object value = owner.get(NEEDS) instanceof Map<?, ?> map ? map.get(option) : null;
        EditBox box = new EditBox(font, x + 1, y + 1, w - 2, 18, Component.literal(hint));
        box.setMaxLength(1000);
        box.setValue(YamlText.flow(value));
        box.moveCursorToStart(false);
        box.setHint(Component.literal(normally).withStyle(ChatFormatting.DARK_GRAY));
        box.setTooltip(Tooltip.create(Component.literal(hint)));
        addRenderableWidget(SkillEditorScreen.readAsValue(box, changed -> change(needs -> {
            if (changed == null) needs.remove(option);
            else needs.put(option, changed);
        })));
        if (choose) addRenderableWidget(Button.builder(Component.literal("v"), pressed -> change(needs -> choose(this, option, needs)))
                .tooltip(Tooltip.create(Component.literal("Choose one"))).bounds(x + w + 2, y, 18, 20).build());
    }

    private void change(Consumer<Map<String, Object>> change) { change.accept(Draft.mapIn(owner, NEEDS)); }

    @Override
    public void onClose() {
        if (owner.get(NEEDS) instanceof Map<?, ?> map && map.isEmpty()) owner.remove(NEEDS);
        minecraft.setScreen(back);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 16, 0xFFFFFFFF);
        List<String> labels = List.of("Class", "Job level", "Magic level", "But not");
        for (int i = 0; i < labels.size(); i++) graphics.drawString(font, labels.get(i), left(), TOP + i * ROW + 6, 0xFFC8C8D0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
