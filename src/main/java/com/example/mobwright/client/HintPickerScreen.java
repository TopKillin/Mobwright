package com.example.mobwright.client;

import com.example.mobwright.mob.MobDraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.function.Consumer;

/** Choose a goal or target from a list that says what each of them does. One click is enough. */
final class HintPickerScreen extends Screen {
    private final Screen back;
    private final Map<String, MobDraft.Hint> hints;
    private final Consumer<String> onChoose;

    HintPickerScreen(Screen back, String title, Map<String, MobDraft.Hint> hints, Consumer<String> onChoose) {
        super(Component.literal(title));
        this.back = back;
        this.hints = hints;
        this.onChoose = onChoose;
    }

    @Override
    protected void init() {
        HintList list = addRenderableWidget(new HintList());
        hints.forEach(list::add);
        addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> onClose()).bounds(width / 2 - 50, height - 26, 100, 20).build());
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private final class HintList extends ObjectSelectionList<HintList.Row> {
        HintList() { super(Minecraft.getInstance(), HintPickerScreen.this.width - 16, HintPickerScreen.this.height - 60, 26, 16); setX(8); }

        void add(String name, MobDraft.Hint hint) { addEntry(new Row(name, hint.text())); }

        @Override
        public int getRowWidth() { return width - 20; }

        @Override
        protected int getScrollbarPosition() { return getRight() - 6; }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final String name;
            private final String text;

            Row(String name, String text) {
                this.name = name;
                this.text = text;
            }

            private void choose() {
                onChoose.accept(name);
                // Unless choosing opened another screen.
                if (minecraft.screen == HintPickerScreen.this) onClose();
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int rowWidth, int rowHeight, int mouseX, int mouseY,
                               boolean hovered, float partialTick) {
                graphics.drawString(font, name, left + 2, top + 2, hovered ? 0xFFFFFF80 : 0xFFFFFFFF);
                graphics.drawString(font, font.plainSubstrByWidth(text, rowWidth - 106), left + 102, top + 2, 0xFFB0B0B8);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                choose();
                return true;
            }

            @Override
            public boolean keyPressed(int key, int scanCode, int modifiers) {
                if (!net.minecraft.client.gui.navigation.CommonInputs.selected(key)) return false;
                choose();
                return true;
            }

            @Override
            public Component getNarration() { return Component.literal(name + ". " + text); }
        }
    }
}
