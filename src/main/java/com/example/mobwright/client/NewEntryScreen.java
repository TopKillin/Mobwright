package com.example.mobwright.client;

import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.network.EditorPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Locale;

/** Asks for the id of a new mob or NPC, or of a copy. When it's made, the server opens the editor. */
final class NewEntryScreen extends Screen {
    @Nullable private final ManagerScreen back;
    private final EntryKind kind;
    /** What it's a copy of, or empty. */
    private final String original;
    private String base;
    private String id = "";
    private Component problem = Component.empty();

    private NewEntryScreen(@Nullable ManagerScreen back, EntryKind kind, String original, String base) {
        super(Component.literal(original.isEmpty() ? "New " + kind.label() : "Copy " + original));
        this.back = back;
        this.kind = kind;
        this.original = original;
        this.base = base;
    }

    static NewEntryScreen create(@Nullable ManagerScreen back, EntryKind kind, String base) { return new NewEntryScreen(back, kind, "", base); }

    static NewEntryScreen copy(ManagerScreen back, EntryKind kind, String original) {
        NewEntryScreen screen = new NewEntryScreen(back, kind, original, "");
        screen.id = original + "_2";
        return screen;
    }

    @Nullable
    ManagerScreen manager() { return back; }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 44;
        EditBox box = new EditBox(font, x + 1, y + 13, 198, 18, Component.literal("Id"));
        box.setMaxLength(60);
        box.setValue(id);
        box.setHint(Component.literal(kind == EntryKind.MOB ? "stone_golem" : "old_fisherman").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        // Ids can't have spaces or capitals, so nobody needs to learn that the hard way.
        box.setFilter(text -> tidy(text).matches("[a-z0-9_-]*"));
        box.setResponder(text -> id = tidy(text));
        addRenderableWidget(box);
        setInitialFocus(box);
        if (hasBase()) {
            addRenderableWidget(Button.builder(Component.literal("Base: " + MobPickerScreen.nameOf(base)),
                            button -> minecraft.setScreen(new MobPickerScreen(this, minecraft.level, "Base", base, null, chosen -> base = chosen)))
                    .tooltip(Tooltip.create(Component.literal("The normal mob it's made from, also from other mods. You can change it later")))
                    .bounds(x, y + 36, 200, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Create"), button -> send()).bounds(x, y + 62, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> onClose()).bounds(x + 102, y + 62, 98, 20).build());
    }

    private static String tidy(String text) { return text.toLowerCase(Locale.ROOT).replace(' ', '_'); }

    private boolean hasBase() { return kind == EntryKind.MOB && original.isEmpty(); }

    private void send() {
        if (id.isEmpty()) {
            problem("Give it an id first");
            return;
        }
        PacketDistributor.sendToServer(original.isEmpty() ? new EditorPayloads.Act(EditorPayloads.Action.CREATE, kind, id, base)
                : new EditorPayloads.Act(EditorPayloads.Action.COPY, kind, original, id));
    }

    void problem(String text) { problem = Component.literal(text); }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == 257 || key == 335) && getFocused() instanceof EditBox) { // enter
            send();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int y = height / 2 - 44;
        graphics.drawCenteredString(font, title, width / 2, y - 18, 0xFFFFFFFF);
        graphics.drawString(font, "Its id, for commands and files:", width / 2 - 100, y, 0xFFC8C8D0);
        int line = 0;
        for (var text : font.split(problem, 300)) graphics.drawCenteredString(font, text, width / 2, y + 90 + 10 * line++, EditorScreen.BAD);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
