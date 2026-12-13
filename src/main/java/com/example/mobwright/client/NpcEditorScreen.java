package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.ModEntities;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.Dialog;
import com.example.mobwright.npc.NpcDraft;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.npc.Role;
import com.example.mobwright.work.Job;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The NPC editor. It changes an {@link NpcDraft}. "Save" sends that to the server, which checks it
 * and writes it to the NPC's file.
 */
final class NpcEditorScreen extends Screen {
    private enum Tab {
        LOOK("Look"), GEAR("Gear"), BEHAVIOUR("Behaviour"), ROLE("Role"), DIALOG("Dialog");

        private final String label;

        Tab(String label) { this.label = label; }
    }

    private static final Map<String, EquipmentSlot> GEAR = new LinkedHashMap<>();

    static {
        GEAR.put("hand", EquipmentSlot.MAINHAND);
        GEAR.put("offhand", EquipmentSlot.OFFHAND);
        GEAR.put("head", EquipmentSlot.HEAD);
        GEAR.put("chest", EquipmentSlot.CHEST);
        GEAR.put("legs", EquipmentSlot.LEGS);
        GEAR.put("feet", EquipmentSlot.FEET);
    }

    private static final int TOP = 32;
    private static final int ROW = 22;
    private static final int PREVIEW_WIDTH = 92;
    private static final int LABEL_WIDTH = 78;
    private static final int LABEL_COLOR = 0xFFC8C8D0;
    private static final int GOOD = 0xFF70E070;
    private static final int BAD = 0xFFFF7070;

    private record Label(String text, int x, int y) {}

    private final String id;
    private final NpcDraft draft;
    private final List<Label> labels = new ArrayList<>();
    private Tab tab = Tab.LOOK;
    private int page;
    private int firstAnswer;
    private int firstTrade;
    private final List<String> factions;

    /** The draft as it is in the file, to know if there are unsaved changes. */
    private String saved;
    private String sent = "";
    /** The draft when we warned about losing it. After another change we warn again. */
    private String warnedAbout = "";
    private Component status = Component.empty();
    private int statusColor = GOOD;

    /** Only exists on this screen. */
    private final NpcEntity preview;
    private String previewed = "";

    NpcEditorScreen(EditorPayloads.Open payload, ClientLevel level) {
        super(Component.literal("Edit " + payload.id()));
        this.id = payload.id();
        this.draft = new NpcDraft(id, payload.yaml());
        this.saved = draft.yaml();
        this.factions = payload.factions();
        this.preview = new NpcEntity(ModEntities.NPC.get(), level);
    }

    // ------------------------------------------------------------------ building the screen

    @Override
    protected void init() {
        labels.clear();
        int tabWidth = (width - 16) / Tab.values().length;
        for (Tab each : Tab.values()) {
            Button button = addRenderableWidget(Button.builder(Component.literal(each.label), pressed -> {
                tab = each;
                rebuildWidgets();
            }).bounds(8 + each.ordinal() * tabWidth, 6, tabWidth - 2, 20).build());
            button.active = each != tab;
        }
        addRenderableWidget(Button.builder(Component.literal("Save"), button -> save()).bounds(width - 128, height - 26, 58, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose()).bounds(width - 66, height - 26, 58, 20).build());

        switch (tab) {
            case LOOK -> initLook();
            case GEAR -> initGear();
            case BEHAVIOUR -> initBehaviour();
            case ROLE -> initRole();
            case DIALOG -> initDialog();
        }
    }

    private void initLook() {
        textRow(0, "Name", "name", id, "Use & codes for colors, like &6Gold");
        textRow(1, "Second line", "title", "", "Shown under the name, like &7Fisherman");
        choiceRow(2, "Skin", "skin", "Normal", files(SkinFiles.FOLDER, ".png"),
                "PNG files from config/mobwright/skins. New file? Press \"Find new files\"");
        textRow(3, "Or player skin", "player-skin", "", "Name of a Minecraft player. It wears whatever skin they have now");
        flagRow(4, "Slim arms", "slim", false, "Narrow arms, for skins made for the Alex model");
        choiceRow(5, "Model", "model", "None (use skin)", files("geo", ".geo.json"), "Blockbench models from config/mobwright/models");
        mobRow(6);
        textRow(7, "Size", "scale", "1", "1 is normal, 2 is twice as big");
        addRenderableWidget(Button.builder(Component.literal("Find new files"), button ->
                        ClientFiles.refresh().thenRunAsync(this::rebuildIfOpen, minecraft))
                .tooltip(Tooltip.create(Component.literal("Loads skins and models you just added to your own folders")))
                .bounds(8, height - 50, PREVIEW_WIDTH - 4, 20).build());
    }

    private void mobRow(int row) {
        String current = draft.text("looks-like");
        String name = current.isBlank() ? MobPickerScreen.NONE
                : EntityType.byString(current).map(type -> type.getDescription().getString()).orElse(current);
        labels.add(new Label("Looks like", formX(), TOP + row * ROW + 6));
        addRenderableWidget(Button.builder(Component.literal(name), button -> minecraft.setScreen(new MobPickerScreen(this, minecraft.level,
                        current, chosen -> draft.setText("looks-like", chosen))))
                .tooltip(Tooltip.create(Component.literal("Any mob in the game, also from other mods. If you chose a model, that one is used instead")))
                .bounds(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20).build());
    }

    private void rebuildIfOpen() {
        if (minecraft.screen == this) rebuildWidgets();
    }

    private void initGear() {
        int row = 0;
        for (String slot : GEAR.keySet()) {
            String label = Character.toUpperCase(slot.charAt(0)) + slot.substring(1);
            textBox(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, draft.gear(slot), 1000,
                    "An item, written like in /give: iron_sword", value -> draft.setGear(slot, value));
            labels.add(new Label(label, formX(), TOP + row * ROW + 6));
            row++;
        }
    }

    private void initBehaviour() {
        flagRow(0, "Looks at you", "look-at-players", true, "Turns its head to players nearby");
        textRow(1, "Wanders", "wander", "0", "How many blocks it walks around its place. Empty or 0: stands still");
        flagRow(2, "Can be hurt", "can-be-hurt", false, "If it dies, it's gone from that spot");
        textRow(3, "Health", "health", "20", "Normally 20, like a player");
    }

    private static final Map<String, String> JOB_HINTS = Map.of(
            "farmer", "Harvests and plants fields",
            "lumberjack", "Cuts down trees and plants new ones",
            "miner", "Mines ores it can see, and digs for tasks",
            "gatherer", "Picks up things from the ground",
            "hauler", "Brings things from chest to chest",
            "builder", "Makes buildings for tasks");

    private void initRole() {
        choiceRow(0, "Faction", "faction", "None", factions, "Whose side it's on. Factions are files in config/mobwright/factions");
        choice(1, "Role", draft.role(), "None", Role.TYPES, "Its job", value -> {
            draft.setRole(value);
            firstTrade = 0;
            rebuildWidgets();
        });
        switch (draft.role()) {
            case "guard" -> {
                roleRow(2, "Damage", "damage", "3", "Per hit or arrow. A sword adds its own damage");
                roleRow(3, "Range", "range", "16", "How many blocks around its place it protects");
                roleFlagRow(4, "Monsters", "monsters", "Also fights ordinary monsters, not just enemies of its faction");
                labels.add(new Label("Give it a sword or bow under Gear", formX(), TOP + 5 * ROW + 6));
            }
            case "follower" -> {
                roleRow(2, "Price", "price", "free", "What it costs to hire, like 5 emerald");
                roleRow(3, "Minutes", "time", "20", "How long it stays with you. 0 is forever");
                roleFlagRow(4, "Fights", "fights", "Helps you in a fight");
                roleRow(5, "Damage", "damage", "3", "Per hit or arrow. A sword adds its own damage");
            }
            case "trader" -> initTrades();
            case "worker" -> {
                labels.add(new Label("Jobs", formX(), TOP + 2 * ROW + 6));
                int w = (formWidth() - LABEL_WIDTH) / 3;
                for (int i = 0; i < Job.TYPES.size(); i++) {
                    String job = Job.TYPES.get(i);
                    addRenderableWidget(CycleButton.booleanBuilder(Component.literal(job).withStyle(ChatFormatting.GREEN),
                                    Component.literal(job).withStyle(ChatFormatting.DARK_GRAY))
                            .withInitialValue(draft.hasJob(job)).displayOnlyValue()
                            .withTooltip(value -> Tooltip.create(Component.literal(JOB_HINTS.get(job) + (value ? ". Click to take this job away" : ""))))
                            .create(formX() + LABEL_WIDTH + i % 3 * w, TOP + (2 + i / 3) * ROW, w - 2, 20, Component.literal(job),
                                    (button, value) -> draft.setJob(job, value)));
                }
                roleRow(4, "Range", "range", "16", "How many blocks around its place it works. At most 32");
                roleRow(5, "Chests", "storage", "any", "The name of the chests it uses. Name a chest in an anvil before you place it");
                choice(6, "Time", draft.roleText("time"), "always", List.of("day", "night"), "When it works", value -> draft.setRoleText("time", value));
            }
            default -> {}
        }
    }

    private void initTrades() {
        roleRow(2, "Restock", "restock", "20", "Minutes until things with a limited stock are back. The stock itself is set in the file");
        int x = formX();
        int w = formWidth();
        int itemWidth = (w - 24) * 2 / 5;
        int priceWidth = (w - 24 - itemWidth) / 2;
        int headerY = TOP + 3 * ROW;
        labels.add(new Label("For", x + itemWidth + 2, headerY + 4));
        labels.add(new Label("And for", x + itemWidth + priceWidth + 4, headerY + 4));

        List<Map<String, Object>> trades = draft.trades();
        int rowsTop = headerY + 16;
        int visible = Math.max(1, (height - 30 - rowsTop) / ROW);
        int rows = trades.size() + 1; // one more for the "add" button
        firstTrade = Mth.clamp(firstTrade, 0, Math.max(0, rows - visible));
        labels.add(new Label(rows > visible ? "Sells (scroll)" : "Sells", x, headerY + 4));
        for (int i = firstTrade; i < Math.min(rows, firstTrade + visible); i++) {
            int y = rowsTop + (i - firstTrade) * ROW;
            if (i == trades.size()) {
                smallButton("Add trade", x, y, 80, "Something it sells. To let it buy things, sell emeralds for them", true, () -> {
                    draft.addTrade();
                    firstTrade = Integer.MAX_VALUE;
                    rebuildWidgets();
                });
                continue;
            }
            int number = i;
            Map<String, Object> trade = trades.get(i);
            textBox(x, y, itemWidth, NpcDraft.tradeItem(trade), 1000, "What the player gets, like 3 bread", value -> NpcDraft.setTradeItem(trade, value));
            textBox(x + itemWidth + 2, y, priceWidth, NpcDraft.price(trade, 0), 1000, "What it costs, like 1 emerald", value -> NpcDraft.setPrice(trade, 0, value));
            textBox(x + itemWidth + priceWidth + 4, y, priceWidth, NpcDraft.price(trade, 1), 1000, "Optional: a second item it costs", value -> NpcDraft.setPrice(trade, 1, value));
            smallButton("x", x + w - 18, y, 18, "Remove this trade", true, () -> {
                draft.removeTrade(number);
                rebuildWidgets();
            });
        }
    }

    private void initDialog() {
        int x = 8;
        int w = width - 16;
        if (draft.pages.isEmpty()) {
            labels.add(new Label("This NPC doesn't say anything yet.", x, TOP + 6));
            addRenderableWidget(Button.builder(Component.literal("Let it talk"), button -> {
                page = 0;
                draft.addPage();
                rebuildWidgets();
            }).bounds(x, TOP + 20, 100, 20).build());
            return;
        }
        page = Mth.clamp(page, 0, draft.pages.size() - 1);
        NpcDraft.Page current = draft.pages.get(page);

        // Which page.
        smallButton("<", x, TOP, 20, "Previous page", page > 0, () -> goToPage(page - 1));
        EditBox name = textBox(x + 22, TOP, 90, current.name, 40, "The page's name. A talk begins at \"start\"", value -> {});
        name.setResponder(value -> name.setTextColor(draft.rename(current, value) ? 0xFFE0E0E0 : BAD));
        name.setEditable(!current.name.equals(Dialog.START));
        smallButton(">", x + 114, TOP, 20, "Next page", page < draft.pages.size() - 1, () -> goToPage(page + 1));
        labels.add(new Label("Page " + (page + 1) + " of " + draft.pages.size(), x + 140, TOP + 6));
        smallButton("New page", x + w - 116, TOP, 56, "Adds a page. Then let an answer go to it", true, () -> {
            draft.addPage();
            goToPage(draft.pages.size() - 1);
        });
        smallButton("Delete", x + w - 58, TOP, 58, current.name.equals(Dialog.START) ? "Removes the whole dialog" : "Removes this page", true, () -> {
            draft.remove(current);
            goToPage(Math.max(0, page - 1));
        });

        // What it says.
        MultiLineEditBox text = new MultiLineEditBox(font, x, TOP + 24, w, 46,
                Component.literal("What the NPC says. {player} becomes the player's name"), Component.literal("Text"));
        text.setCharacterLimit(4000);
        text.setValue(current.text);
        text.setValueListener(value -> current.text = value);
        addRenderableWidget(text);

        // The answers.
        int headerY = TOP + 74;
        int goToWidth = Math.min(100, w / 4);
        int commandWidth = Math.min(130, w / 4);
        int textWidth = w - goToWidth - commandWidth - 28;
        int goToX = x + textWidth + 2;
        int commandX = goToX + goToWidth + 2;
        labels.add(new Label("Answers", x, headerY + 4));
        labels.add(new Label("Goes to", goToX, headerY + 4));
        labels.add(new Label("Command", commandX, headerY + 4));

        int rowsTop = headerY + 16;
        int visible = Math.max(1, (height - 30 - rowsTop) / ROW);
        int rows = current.answers.size() + (current.answers.size() < Dialog.MAX_ANSWERS ? 1 : 0); // one more for the "add" button
        firstAnswer = Mth.clamp(firstAnswer, 0, Math.max(0, rows - visible));
        for (int i = firstAnswer; i < Math.min(rows, firstAnswer + visible); i++) {
            int y = rowsTop + (i - firstAnswer) * ROW;
            if (i == current.answers.size()) {
                smallButton("Add answer", x, y, 80, "Without answers there's only a Goodbye button", true, () -> {
                    current.answers.add(new NpcDraft.Answer());
                    firstAnswer = Integer.MAX_VALUE;
                    rebuildWidgets();
                });
                continue;
            }
            NpcDraft.Answer answer = current.answers.get(i);
            textBox(x, y, textWidth, answer.text, 500, "What the player can say", value -> answer.text = value);

            List<String> targets = new ArrayList<>(List.of(""));
            draft.pages.forEach(each -> targets.add(each.name));
            if (!targets.contains(answer.goTo)) targets.add(answer.goTo);
            addRenderableWidget(CycleButton.<String>builder(value -> Component.literal(value.isEmpty() ? "(ends talk)" : value))
                    .withValues(targets).withInitialValue(answer.goTo).displayOnlyValue()
                    .withTooltip(value -> Tooltip.create(Component.literal("The page that comes next")))
                    .create(goToX, y, goToWidth, 20, Component.literal("Goes to"), (button, value) -> answer.goTo = value));

            String command = answer.command();
            EditBox commandBox = textBox(commandX, y, commandWidth, command == null ? "(see file)" : command, 1000, command == null
                    ? "This answer does other things. Change them in the file under \"do:\""
                    : "Optional. @s is the player, like: give @s bread", command == null ? value -> {} : answer::setCommand);
            commandBox.setEditable(command != null);
            smallButton("x", x + w - 20, y, 20, "Remove this answer", true, () -> {
                current.answers.remove(answer);
                rebuildWidgets();
            });
        }
        if (rows > visible) labels.add(new Label("scroll for more", x + 50, headerY + 4));
    }

    private void goToPage(int number) {
        page = number;
        firstAnswer = 0;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        if (tab == Tab.ROLE && draft.role().equals("trader") && scrollY != 0) {
            firstTrade = Math.max(0, firstTrade - (int) Math.signum(scrollY));
            rebuildWidgets();
            return true;
        }
        if (tab != Tab.DIALOG || scrollY == 0) return false;
        int before = firstAnswer;
        firstAnswer = Math.max(0, firstAnswer - (int) Math.signum(scrollY));
        if (before != firstAnswer) rebuildWidgets();
        return true;
    }

    // ------------------------------------------------------------------ rows

    private int formX() { return 8 + PREVIEW_WIDTH + 6; }
    private int formWidth() { return Math.min(320, width - 8 - formX()); }

    private EditBox textBox(int x, int y, int w, String value, int maxLength, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(font, x + 1, y + 1, w - 2, 18, Component.literal(hint));
        box.setMaxLength(maxLength);
        box.setValue(value);
        box.moveCursorToStart(false);
        box.setResponder(onChange);
        box.setTooltip(Tooltip.create(Component.literal(hint)));
        return addRenderableWidget(box);
    }

    /** @param normally shown in grey while the box is empty */
    private void textRow(int row, String label, String key, String normally, String hint) {
        textRow(row, label, draft.text(key), normally, hint, value -> draft.setText(key, value));
    }

    private void roleRow(int row, String label, String key, String normally, String hint) {
        textRow(row, label, draft.roleText(key), normally, hint, value -> draft.setRoleText(key, value));
    }

    private void textRow(int row, String label, String value, String normally, String hint, Consumer<String> onChange) {
        labels.add(new Label(label, formX(), TOP + row * ROW + 6));
        textBox(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, value, 200, hint, onChange)
                .setHint(Component.literal(normally).withStyle(ChatFormatting.DARK_GRAY));
    }

    private void flagRow(int row, String label, String key, boolean normally, String hint) {
        flag(row, label, draft.flag(key, normally), hint, value -> draft.setFlag(key, value, normally));
    }

    /** These are all "yes" unless the file says otherwise. */
    private void roleFlagRow(int row, String label, String key, String hint) {
        boolean off = List.of("false", "no", "off").contains(draft.roleText(key));
        flag(row, label, !off, hint, value -> draft.setRoleText(key, value ? "" : "false"));
    }

    private void flag(int row, String label, boolean current, String hint, Consumer<Boolean> onChange) {
        labels.add(new Label(label, formX(), TOP + row * ROW + 6));
        addRenderableWidget(CycleButton.booleanBuilder(Component.literal("Yes"), Component.literal("No"))
                .withInitialValue(current).displayOnlyValue()
                .withTooltip(value -> Tooltip.create(Component.literal(hint)))
                .create(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20, Component.literal(label),
                        (button, value) -> onChange.accept(value)));
    }

    private void choiceRow(int row, String label, String key, String none, List<String> names, String hint) {
        choice(row, label, draft.text(key), none, names, hint, value -> draft.setText(key, value));
    }

    /** @param none shown for an empty value */
    private void choice(int row, String label, String current, String none, List<String> names, String hint, Consumer<String> onChange) {
        List<String> values = new ArrayList<>(List.of(""));
        values.addAll(names);
        if (!values.contains(current)) values.add(current);
        labels.add(new Label(label, formX(), TOP + row * ROW + 6));
        addRenderableWidget(CycleButton.<String>builder(value -> Component.literal(value.isEmpty() ? none : value))
                .withValues(values).withInitialValue(current).displayOnlyValue()
                .withTooltip(value -> Tooltip.create(Component.literal(hint)))
                .create(formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH, 20, Component.literal(label),
                        (button, value) -> onChange.accept(value)));
    }

    private void smallButton(String text, int x, int y, int w, String hint, boolean active, Runnable onPress) {
        Button button = addRenderableWidget(Button.builder(Component.literal(text), pressed -> onPress.run())
                .tooltip(Tooltip.create(Component.literal(hint))).bounds(x, y, w, 20).build());
        button.active = active;
    }

    /** The names of our own files in a resource folder, without their ending. */
    private List<String> files(String folder, String ending) {
        return minecraft.getResourceManager().listResources(folder, location -> location.getNamespace().equals(MobwrightMod.MODID)
                        && location.getPath().endsWith(ending)).keySet().stream()
                .map(location -> location.getPath().substring(folder.length() + 1, location.getPath().length() - ending.length()))
                .sorted().toList();
    }

    // ------------------------------------------------------------------ saving

    private void save() {
        sent = draft.yaml();
        status("Saving...", GOOD);
        PacketDistributor.sendToServer(new EditorPayloads.Save(id, sent));
    }

    void onResult(EditorPayloads.SaveResult result) {
        if (!result.id().equals(id)) return;
        if (result.problems().isEmpty()) {
            saved = sent;
            status("Saved", GOOD);
        } else {
            status(String.join("\n", result.problems()), BAD);
        }
    }

    private void status(String text, int color) {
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
        super.onClose();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void tick() {
        preview.setDisguise(LookPreviews.of(draft.text("looks-like")));
        String now = draft.yaml();
        if (now.equals(previewed)) return;
        previewed = now;
        preview.setLook(draft.text("skin"), draft.text("player-skin"), draft.flag("slim", false));
        preview.setData(ModAttachments.MODEL, ModelLook.of(draft.text("model")));
        GEAR.forEach((key, slot) -> preview.setItemSlot(slot, item(draft.gear(key))));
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
        if (tab != Tab.DIALOG) {
            int bottom = height - (tab == Tab.LOOK ? 54 : 30);
            drawPreview(graphics, preview, 8, TOP, 8 + PREVIEW_WIDTH - 4, bottom, mouseX, mouseY);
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
}
