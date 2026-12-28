package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.ModEntities;
import com.example.mobwright.editor.Draft;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.mob.MobDraft;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.skill.SkillParts;
import com.example.mobwright.skill.Trigger;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What the mob editor and the NPC editor have in common: tabs, rows with boxes and buttons, the preview, and saving.
 * It changes a {@link Draft}. "Save" sends that to the server, which checks it and writes it to the file.
 */
abstract class EditorScreen<D extends Draft> extends Screen {
    private static final Map<String, EquipmentSlot> GEAR = new LinkedHashMap<>();

    static {
        GEAR.put("hand", EquipmentSlot.MAINHAND);
        GEAR.put("offhand", EquipmentSlot.OFFHAND);
        GEAR.put("head", EquipmentSlot.HEAD);
        GEAR.put("chest", EquipmentSlot.CHEST);
        GEAR.put("legs", EquipmentSlot.LEGS);
        GEAR.put("feet", EquipmentSlot.FEET);
    }

    protected static final int TOP = 32;
    protected static final int ROW = 22;
    protected static final int PREVIEW_WIDTH = 92;
    protected static final int LABEL_WIDTH = 78;
    private static final int LABEL_COLOR = 0xFFC8C8D0;
    static final int GOOD = 0xFF70E070;
    static final int BAD = 0xFFFF7070;

    private record Label(String text, int x, int y) {}

    /** Makes the boxes and buttons of one row in a list. */
    protected interface RowMaker {
        void make(int index, int y);
    }

    /** Where to go when this closes. Null for back to the game. */
    @Nullable private final ManagerScreen back;
    private final EntryKind kind;
    protected final String id;
    protected final D draft;
    /** What's in the skills folder, and what each does. */
    private final Map<String, String> sharedSkills;
    private final List<Label> labels = new ArrayList<>();
    protected int tab;
    /** The first row that shows of the list on this tab, if it has one. */
    protected int firstRow;
    private boolean hasList;

    /** The draft as it is in the file, to know if there are unsaved changes. */
    private String saved;
    private String sent = "";
    /** The draft when we warned about losing it. After another change we warn again. */
    private String warnedAbout = "";
    private Component status = Component.empty();
    private int statusColor = GOOD;

    /** Only exists on this screen. It's an NPC for mobs too, because an NPC can look like anything. */
    protected final NpcEntity preview;
    private String previewed = "";

    protected EditorScreen(EditorPayloads.Open payload, D draft, ClientLevel level, @Nullable ManagerScreen back) {
        super(Component.literal("Edit " + payload.id()));
        this.back = back;
        this.kind = payload.kind();
        this.id = payload.id();
        this.draft = draft;
        this.sharedSkills = payload.skills();
        this.saved = draft.yaml();
        this.preview = new NpcEntity(ModEntities.NPC.get(), level);
    }

    protected abstract List<String> tabs();

    /** Adds everything on the current tab. */
    protected abstract void initTab();

    /** How much room the preview leaves under it, or -1 if this tab has no preview. */
    protected abstract int belowPreview();

    /** Makes the preview look like the draft. Gear and model are done already. */
    protected abstract void updatePreview();

    /** The option with the mob it looks like. */
    protected abstract String disguise();

    // ------------------------------------------------------------------ building the screen

    @Override
    protected void init() {
        labels.clear();
        hasList = false;
        int tabWidth = (width - 16) / tabs().size();
        for (int i = 0; i < tabs().size(); i++) {
            int number = i;
            Button button = addRenderableWidget(Button.builder(Component.literal(tabs().get(i)), pressed -> {
                tab = number;
                firstRow = 0;
                rebuildWidgets();
            }).bounds(8 + i * tabWidth, 6, tabWidth - 2, 20).build());
            button.active = i != tab;
        }
        addRenderableWidget(Button.builder(Component.literal("Save"), button -> save()).bounds(width - 128, height - 26, 58, 20).build());
        addRenderableWidget(Button.builder(Component.literal(back == null ? "Close" : "Back"), button -> onClose()).bounds(width - 66, height - 26, 58, 20).build());
        initTab();
        tick(); // so the preview is right from the first moment
    }

    private void rebuildIfOpen() {
        if (minecraft.screen == this) rebuildWidgets();
    }

    /** Skins and models the player just added to their own folders. */
    protected void newFilesButton() {
        addRenderableWidget(Button.builder(Component.literal("Find new files"), button ->
                        ClientFiles.refresh().thenRunAsync(this::rebuildIfOpen, minecraft))
                .tooltip(Tooltip.create(Component.literal("Loads skins and models you just added to your own folders")))
                .bounds(8, height - 50, PREVIEW_WIDTH - 4, 20).build());
    }

    protected void gearRows() {
        int row = 0;
        for (String slot : GEAR.keySet()) {
            String label = Character.toUpperCase(slot.charAt(0)) + slot.substring(1);
            textBox(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, draft.gear(slot), 1000,
                    "An item, written like in /give: iron_sword", value -> draft.setGear(slot, value));
            labelRow(row++, label);
        }
    }

    /**
     * Makes the rows of a list that fit on the screen, and lets the mouse wheel move through the others.
     *
     * @param rows how many there are
     * @return true if some don't fit
     */
    protected boolean list(int top, int rows, RowMaker maker) {
        int visible = Math.max(1, (height - 30 - top) / ROW);
        firstRow = Mth.clamp(firstRow, 0, Math.max(0, rows - visible));
        hasList = true;
        for (int i = firstRow; i < Math.min(rows, firstRow + visible); i++) maker.make(i, top + (i - firstRow) * ROW);
        return rows > visible;
    }

    /** Something was added to the list. */
    protected void showEnd() {
        firstRow = Integer.MAX_VALUE;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        if (!hasList || scrollY == 0) return false;
        int before = firstRow;
        firstRow = Math.max(0, firstRow - (int) Math.signum(scrollY));
        if (before != firstRow) rebuildWidgets();
        return true;
    }

    // ------------------------------------------------------------------ rows

    protected int formX() { return 8 + PREVIEW_WIDTH + 6; }

    protected int formWidth() { return Math.min(320, width - 8 - formX()); }

    protected void label(String text, int x, int y) { labels.add(new Label(text, x, y)); }

    protected void labelRow(int row, String text) { label(text, formX(), TOP + row * ROW + 6); }

    protected EditBox textBox(int x, int y, int w, String value, int maxLength, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(font, x + 1, y + 1, w - 2, 18, Component.literal(hint));
        box.setMaxLength(maxLength);
        box.setValue(value);
        box.moveCursorToStart(false);
        box.setResponder(onChange);
        box.setTooltip(Tooltip.create(Component.literal(hint)));
        return addRenderableWidget(box);
    }

    /** @param normally shown in grey while the box is empty */
    protected void textRow(int row, String label, String key, String normally, String hint) {
        if (draft.isComplicated(key)) textRow(row, label, "(see file)", "", "This can only be changed in the file", value -> {}).setEditable(false);
        else textRow(row, label, draft.text(key), normally, hint, value -> draft.setText(key, value));
    }

    protected EditBox textRow(int row, String label, String value, String normally, String hint, Consumer<String> onChange) {
        labelRow(row, label);
        EditBox box = textBox(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, value, 200, hint, onChange);
        box.setHint(Component.literal(normally).withStyle(ChatFormatting.DARK_GRAY));
        return box;
    }

    protected void flagRow(int row, String label, String key, boolean normally, String hint) {
        flag(row, label, draft.flag(key, normally), hint, value -> draft.setFlag(key, value, normally));
    }

    protected void flag(int row, String label, boolean current, String hint, Consumer<Boolean> onChange) {
        labelRow(row, label);
        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("Yes"), Component.literal("No"))
                .withInitialValue(current).displayOnlyValue()
                .withTooltip(value -> Tooltip.create(Component.literal(hint)))
                .create(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20, Component.literal(label),
                        (button, value) -> onChange.accept(value)));
    }

    protected void choiceRow(int row, String label, String key, String none, List<String> names, String hint) {
        choice(row, label, draft.text(key), none, names, hint, value -> draft.setText(key, value));
    }

    /** @param none shown for an empty value */
    protected void choice(int row, String label, String current, String none, List<String> names, String hint, Consumer<String> onChange) {
        List<String> values = new ArrayList<>(List.of(""));
        values.addAll(names);
        if (!values.contains(current)) values.add(current);
        labelRow(row, label);
        addRenderableWidget(CycleButton.<String>builder(value -> Component.literal(value.isEmpty() ? none : value))
                .withValues(values).withInitialValue(current).displayOnlyValue()
                .withTooltip(value -> Tooltip.create(Component.literal(hint)))
                .create(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20, Component.literal(label),
                        (button, value) -> onChange.accept(value)));
    }

    /** Opens the list of all mobs. */
    protected void mobRow(int row, String label, String key, @Nullable String none, String hint) {
        String current = draft.text(key);
        labelRow(row, label);
        addRenderableWidget(Button.builder(Component.literal(current.isBlank() && none != null ? none : MobPickerScreen.nameOf(current)),
                        button -> minecraft.setScreen(new MobPickerScreen(this, minecraft.level, label, current, none, chosen -> draft.setText(key, chosen))))
                .tooltip(Tooltip.create(Component.literal(hint)))
                .bounds(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20).build());
    }

    protected void smallButton(String text, int x, int y, int w, String hint, boolean active, Runnable onPress) {
        Button button = addRenderableWidget(Button.builder(Component.literal(text), pressed -> onPress.run())
                .tooltip(Tooltip.create(Component.literal(hint))).bounds(x, y, w, 20).build());
        button.active = active;
    }

    // ------------------------------------------------------------------ skills

    /** What a skill can wait for. */
    Map<String, SkillParts.Part> whens() {
        Map<String, SkillParts.Part> whens = new LinkedHashMap<>(SkillParts.WHEN);
        if (kind == EntryKind.NPC) whens.keySet().retainAll(Trigger.ids(Trigger.FOR_NPCS));
        return whens;
    }

    private void chooseWhen(Consumer<String> onChoose) {
        Map<String, MobDraft.Hint> hints = new LinkedHashMap<>();
        whens().forEach((name, part) -> hints.put(name, new MobDraft.Hint(part.value(), part.text())));
        minecraft.setScreen(new HintPickerScreen(this, "When should it happen?", hints, onChoose));
    }

    private void editSkill(Map<String, Object> skill) { minecraft.setScreen(new SkillEditorScreen(this, skill, sharedSkills)); }

    /** The list of skills, with buttons to add one. */
    protected void skillRows() {
        List<Object> skills = draft.skills();
        int x = formX();
        int w = formWidth();
        smallButton("Add skill", x, TOP, 60, "Something it does when something happens", true, () -> chooseWhen(when -> editSkill(draft.addSkill(when))));
        int next = x + 62;
        if (SpellForge.isAvailable() || !SpellForge.spells.isEmpty()) {
            smallButton("Add spell", next, TOP, 60, "Casts any spell from Spellwright, also your own from the Spell Forge", true,
                    () -> SpellForge.choose(this, spell -> chooseWhen(when -> editSkill(draft.addSpell(spell, when)))));
            next += 62;
        }
        boolean scrolls = list(TOP + ROW + 2, skills.size(), (i, y) -> {
            smallButton("^", x, y, 18, "Goes before the one above it", i > 0, () -> {
                Collections.swap(skills, i, i - 1);
                rebuildWidgets();
            });
            if (skills.get(i) instanceof Map<?, ?>) {
                Map<String, Object> skill = Draft.mapOf(skills, i);
                smallButton(font.plainSubstrByWidth(SkillParts.describe(skill), w - 50), x + 20, y, w - 40, "Click to change it", true, () -> editSkill(skill));
            } else {
                label("(see file)", x + 24, y + 6);
            }
            smallButton("x", x + w - 18, y, 18, "Remove this skill", true, () -> {
                draft.removeSkill(i);
                rebuildWidgets();
            });
        });
        label(skills.isEmpty() ? "No skills yet" : scrolls ? "Scroll for more" : "Top to bottom", next + 6, TOP + 6);
    }

    /** The list of spells changed. */
    void refresh() { rebuildWidgets(); }

    /** The names of our own files in a resource folder, without their ending. */
    static List<String> files(String folder, String ending) {
        return Minecraft.getInstance().getResourceManager().listResources(folder, location -> location.getNamespace().equals(MobwrightMod.MODID)
                        && location.getPath().endsWith(ending)).keySet().stream()
                .map(location -> location.getPath().substring(folder.length() + 1, location.getPath().length() - ending.length()))
                .sorted().toList();
    }

    // ------------------------------------------------------------------ saving

    private void save() {
        sent = draft.yaml();
        status("Saving...", GOOD);
        PacketDistributor.sendToServer(new EditorPayloads.Save(kind, id, sent));
    }

    void onResult(EditorPayloads.SaveResult result) {
        if (result.kind() != kind || !result.id().equals(id)) return;
        String problems = String.join("\n", result.problems());
        if (result.saved()) {
            saved = sent;
            status(problems.isEmpty() ? "Saved" : "Saved, but: " + problems, problems.isEmpty() ? GOOD : 0xFFFFD060);
        } else {
            status(problems, BAD);
        }
    }

    protected void status(String text, int color) {
        status = Component.literal(text);
        statusColor = color;
    }

    @Override
    public void onClose() {
        String now = draft.yaml();
        if (!now.equals(saved) && !now.equals(warnedAbout)) {
            warnedAbout = now;
            status("Not saved yet! Close again to throw your changes away.", BAD);
            return;
        }
        if (back == null) super.onClose();
        else back.comeBack(kind, id);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void tick() {
        setLook(preview, disguise(), draft.text("model"));
        String now = draft.yaml();
        if (now.equals(previewed)) return;
        previewed = now;
        GEAR.forEach((key, slot) -> preview.setItemSlot(slot, item(draft.gear(key))));
        updatePreview();
    }

    /** Nothing while the name is only half typed. */
    private ItemStack item(String text) {
        if (text.isBlank()) return ItemStack.EMPTY;
        try {
            ItemParser.ItemResult item = new ItemParser(minecraft.level.registryAccess()).parse(new StringReader(text));
            return new ItemStack(item.item(), 1, item.components());
        } catch (CommandSyntaxException e) {
            return ItemStack.EMPTY;
        }
    }

    /** A Blockbench model comes before another mob's look, if its file is there. */
    static void setLook(NpcEntity preview, String mob, String model) {
        preview.setDisguise(ModelRenderer.exists(model) ? new CompoundTag() : LookPreviews.of(mob));
        if (!preview.getData(ModAttachments.MODEL).model().equals(model)) preview.setData(ModAttachments.MODEL, ModelLook.of(model));
    }

    /** Big mobs are drawn smaller, so they fit. */
    static void drawPreview(GuiGraphics graphics, NpcEntity npc, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        float size = Math.max(1, Math.max(npc.getBbHeight() / 1.9f, npc.getBbWidth() / 1.2f));
        InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, left, top, right, bottom, Math.max(4, Math.round(50 / size)), 0.0625f,
                mouseX, mouseY, npc);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        for (Label label : labels) graphics.drawString(font, label.text(), label.x(), label.y(), LABEL_COLOR);
        if (belowPreview() >= 0) {
            drawPreview(graphics, preview, 8, TOP, 8 + PREVIEW_WIDTH - 4, height - 30 - belowPreview(), mouseX, mouseY);
        }
        List<FormattedCharSequence> lines = font.split(status, width - 144);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            graphics.drawString(font, lines.get(i), 8, height - (lines.size() > 1 ? 27 : 20) + i * 10, statusColor);
        }
        boolean overStatus = mouseX < width - 136 && mouseY > height - 28;
        if (overStatus && lines.size() > 2) graphics.renderTooltip(font, font.split(status, 250), mouseX, mouseY);
    }

    /** In singleplayer a paused game couldn't save. */
    @Override
    public boolean isPauseScreen() { return false; }

    /** Null if there is no such mob. */
    @Nullable
    protected static EntityType<?> typeOf(String mob) { return mob.isBlank() ? null : EntityType.byString(mob).orElse(null); }
}
