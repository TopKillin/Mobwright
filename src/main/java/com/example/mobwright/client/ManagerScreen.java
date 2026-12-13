package com.example.mobwright.client;

import com.example.mobwright.ModEntities;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.editor.Manager;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All mobs and NPCs in the files, with buttons to make, change, place and delete them. */
final class ManagerScreen extends Screen {
    private static final int SIDE_WIDTH = 130;
    private static final int GREY = 0xFF909098;

    private final NpcEntity preview;
    private List<EditorPayloads.Entry> entries;
    @Nullable private EditorPayloads.Entry chosen;
    private String search = "";
    /** Null for both. */
    @Nullable private EntryKind shown;
    private Component message = Component.empty();
    private boolean good;
    private EntryList list;
    private final List<Button> needChoice = new ArrayList<>();

    ManagerScreen(EditorPayloads.Manager payload, ClientLevel level) {
        super(Component.literal("Mobs and NPCs"));
        this.preview = new NpcEntity(ModEntities.NPC.get(), level);
        this.entries = payload.entries();
        this.message = Component.literal(payload.message());
        this.good = payload.good();
    }

    /** Something changed. */
    void update(EditorPayloads.Manager payload) {
        entries = payload.entries();
        // The answer to comeBack() has nothing to say.
        if (!payload.message().isEmpty()) {
            message = Component.literal(payload.message());
            good = payload.good();
        }
        if (chosen != null) choose(find(chosen.kind(), chosen.id()));
        if (minecraft != null && minecraft.screen == this) list.fill(false);
    }

    /** An editor closed. What it changed should show here. */
    void comeBack(EntryKind kind, String id) {
        message = Component.empty();
        Minecraft.getInstance().setScreen(this);
        choose(find(kind, id));
        list.fill(true);
        send(EditorPayloads.Action.SHOW, kind, id);
    }

    @Nullable
    private EditorPayloads.Entry find(EntryKind kind, String id) {
        return entries.stream().filter(entry -> entry.kind() == kind && entry.id().equals(id)).findFirst().orElse(null);
    }

    private static void send(EditorPayloads.Action action, EntryKind kind, String id) {
        PacketDistributor.sendToServer(new EditorPayloads.Act(action, kind, id, ""));
    }

    // ------------------------------------------------------------------ building the screen

    @Override
    protected void init() {
        needChoice.clear();
        int listWidth = width - SIDE_WIDTH - 24;
        EditBox box = new EditBox(font, 9, 9, listWidth * 3 / 5 - 4, 18, Component.literal("Search"));
        box.setHint(Component.literal("Search"));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            list.fill(true);
        });
        addRenderableWidget(box);
        setInitialFocus(box);
        int filterX = 8 + listWidth * 3 / 5;
        addRenderableWidget(CycleButton.<String>builder(Component::literal).withValues("Mobs + NPCs", "Only mobs", "Only NPCs")
                .withInitialValue(shown == null ? "Mobs + NPCs" : shown == EntryKind.MOB ? "Only mobs" : "Only NPCs").displayOnlyValue()
                .create(filterX, 8, 8 + listWidth - filterX, 20, Component.literal("Show"), (button, value) -> {
                    shown = value.equals("Only mobs") ? EntryKind.MOB : value.equals("Only NPCs") ? EntryKind.NPC : null;
                    list.fill(true);
                }));
        list = addRenderableWidget(new EntryList(listWidth));
        list.fill(true);

        int x = width - SIDE_WIDTH - 8;
        int half = SIDE_WIDTH / 2 - 1;
        choiceButton("Edit", "Change it. A double click does the same", x, height - 98, SIDE_WIDTH, () -> send(EditorPayloads.Action.EDIT, chosen.kind(), chosen.id()));
        choiceButton("Place here", "Puts one where you stand", x, height - 76, half, () -> send(EditorPayloads.Action.PLACE, chosen.kind(), chosen.id()));
        choiceButton("Use wand", "From now on, right-clicking the ground with the wand places this one", x + half + 2, height - 76, half, () -> {
            send(EditorPayloads.Action.PICK, chosen.kind(), chosen.id());
            onClose();
        });
        choiceButton("Copy", "Makes a new one that starts the same", x, height - 54, half,
                () -> minecraft.setScreen(NewEntryScreen.copy(this, chosen.kind(), chosen.id())));
        choiceButton("Delete", "Asks first", x + half + 2, height - 54, half, this::askToDelete);

        addRenderableWidget(Button.builder(Component.literal("New mob"), button -> minecraft.setScreen(NewEntryScreen.create(this, EntryKind.MOB, "minecraft:zombie")))
                .tooltip(Tooltip.create(Component.literal("Make your own version of any mob"))).bounds(x, height - 26, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("New NPC"), button -> minecraft.setScreen(NewEntryScreen.create(this, EntryKind.NPC, "")))
                .tooltip(Tooltip.create(Component.literal("Make someone to talk to, trade with or hire"))).bounds(x + 50, height - 26, 46, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose()).bounds(x + 98, height - 26, 32, 20).build());
        choose(chosen);
    }

    private void choiceButton(String text, String hint, int x, int y, int w, Runnable onPress) {
        needChoice.add(addRenderableWidget(Button.builder(Component.literal(text), button -> onPress.run())
                .tooltip(Tooltip.create(Component.literal(hint))).bounds(x, y, w, 20).build()));
    }

    private void askToDelete() {
        EditorPayloads.Entry entry = chosen;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) send(EditorPayloads.Action.DELETE, entry.kind(), entry.id());
        }, Component.literal("Delete " + entry.id() + "?"), Component.literal("It's taken out of " + entry.file() + ". Its text is kept in config/mobwright/deleted, "
                + "so you can put it back by hand. The ones in the world stay, but " + (entry.kind() == EntryKind.MOB ? "lose their skills." : "won't do anything.")),
                Component.literal("Delete"), Component.literal("Cancel")) {
            @Override
            public boolean isPauseScreen() { return false; }
        });
    }

    private void choose(@Nullable EditorPayloads.Entry entry) {
        chosen = entry;
        needChoice.forEach(button -> button.active = entry != null);
        if (entry == null) return;
        preview.setLook(entry.skin(), entry.playerSkin(), entry.slim());
        for (int i = 0; i < Manager.GEAR.size(); i++) {
            preview.setItemSlot(Manager.GEAR.get(i), i < entry.gear().size() ? entry.gear().get(i) : ItemStack.EMPTY);
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = width - SIDE_WIDTH - 8;
        if (chosen != null) {
            EditorScreen.setLook(preview, chosen.look(), chosen.model());
            EditorScreen.drawPreview(graphics, preview, left, 8, left + SIDE_WIDTH, height - 126, mouseX, mouseY);
            graphics.drawCenteredString(font, font.plainSubstrByWidth(chosen.id(), SIDE_WIDTH), left + SIDE_WIDTH / 2, height - 122, 0xFFFFFFFF);
            graphics.drawCenteredString(font, font.plainSubstrByWidth(chosen.file(), SIDE_WIDTH), left + SIDE_WIDTH / 2, height - 111, GREY);
        } else if (!entries.isEmpty()) {
            graphics.drawCenteredString(font, "Choose one on the left", left + SIDE_WIDTH / 2, height / 2 - 40, GREY);
        }
        if (list.children().isEmpty()) {
            graphics.drawCenteredString(font, entries.isEmpty() ? "Nothing here yet. Make a mob or an NPC!" : "Nothing found", 8 + list.getWidth() / 2, height / 2, GREY);
        }
        List<FormattedCharSequence> lines = font.split(message, list.getWidth());
        for (int i = 0; i < Math.min(2, lines.size()); i++) graphics.drawString(font, lines.get(i), 8, height - 23 + i * 10, good ? EditorScreen.GOOD : EditorScreen.BAD);
        if (lines.size() > 2 && mouseX < left && mouseY > height - 26) graphics.renderTooltip(font, font.split(message, 250), mouseX, mouseY);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private final class EntryList extends ObjectSelectionList<EntryList.Row> {
        EntryList(int width) {
            super(Minecraft.getInstance(), width, ManagerScreen.this.height - 62, 34, 14);
            setX(8);
        }

        @Override
        public int getRowWidth() { return width - 20; }

        @Override
        protected int getScrollbarPosition() { return getRight() - 6; }

        /** @param jump whether to go to the chosen one */
        void fill(boolean jump) {
            double scroll = getScrollAmount();
            clearEntries();
            for (EditorPayloads.Entry entry : entries) {
                String text = (entry.id() + " " + entry.name().getString() + " " + entry.file() + " " + entry.look()).toLowerCase(Locale.ROOT);
                if ((shown == null || entry.kind() == shown) && text.contains(search.toLowerCase(Locale.ROOT).strip())) addEntry(new Row(entry));
            }
            setScrollAmount(jump ? 0 : scroll);
            for (Row row : List.copyOf(children())) {
                if (chosen == null || row.entry.kind() != chosen.kind() || !row.entry.id().equals(chosen.id())) continue;
                setSelected(row);
                if (jump) centerScrollOn(row);
            }
        }

        @Override
        public void setSelected(@Nullable Row row) {
            super.setSelected(row);
            if (row != null) choose(row.entry);
        }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final EditorPayloads.Entry entry;
            private long lastClick;

            Row(EditorPayloads.Entry entry) { this.entry = entry; }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int rowWidth, int rowHeight, int mouseX, int mouseY,
                               boolean hovered, float partialTick) {
                int half = rowWidth / 2;
                graphics.drawString(font, entry.kind() == EntryKind.MOB ? "Mob" : "NPC", left + 2, top + 1, entry.kind() == EntryKind.MOB ? 0xFFE08A5A : 0xFF6FB3E8);
                graphics.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(entry.name(), half - 30)), left + 28, top + 1, 0xFFFFFFFF);
                graphics.drawString(font, font.plainSubstrByWidth(entry.id(), half - 8), left + half, top + 1, GREY);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                EntryList.this.setSelected(this);
                if (Util.getMillis() - lastClick < 300) send(EditorPayloads.Action.EDIT, entry.kind(), entry.id());
                lastClick = Util.getMillis();
                return true;
            }

            @Override
            public Component getNarration() { return entry.name(); }
        }
    }
}
