package com.example.mobwright.client;

import com.example.mobwright.network.DialogPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** What an NPC says, with a button for every answer. The server decides what happens next. */
final class DialogScreen extends Screen {
    private static final int PADDING = 8;
    private static final int LINE = 10;
    private static final int BUTTON_ROW = 22;
    private static final int NAME_COLOR = 0xFFFFD75E;

    private DialogPayloads.Show page;
    private final List<Button> answers = new ArrayList<>();
    private List<FormattedCharSequence> lines = List.of();
    private int left;
    private int top;
    private int boxWidth;
    private int textHeight;
    private int scroll;

    DialogScreen(DialogPayloads.Show page) {
        super(page.speaker());
        this.page = page;
    }

    void show(DialogPayloads.Show next) {
        page = next;
        scroll = 0;
        rebuildWidgets();
    }

    boolean isShowing(int number) { return page.number() == number; }

    @Override
    protected void init() {
        answers.clear();
        boxWidth = Math.min(340, width - 20);
        left = (width - boxWidth) / 2;
        lines = font.split(page.text(), boxWidth - PADDING * 2 - 6);

        int buttons = Math.max(1, page.answers().size()) * BUTTON_ROW;
        int around = PADDING * 2 + LINE + 4 + 6 + buttons;
        textHeight = Math.min(lines.size() * LINE, height - 20 - around);
        top = height - 10 - around - textHeight;

        int y = top + PADDING + LINE + 4 + textHeight + 6;
        if (page.answers().isEmpty()) {
            addAnswer(Component.literal("Goodbye"), -1, y);
        }
        for (int i = 0; i < page.answers().size(); i++) {
            addAnswer(Component.literal((i + 1) + ". ").append(page.answers().get(i)), i, y + i * BUTTON_ROW);
        }
    }

    private void addAnswer(Component text, int answer, int y) {
        answers.add(addRenderableWidget(Button.builder(text, button -> choose(answer))
                .bounds(left + PADDING, y, boxWidth - PADDING * 2, 20).build()));
    }

    private void choose(int answer) {
        // Wait for the server to show the next page or close the screen.
        answers.forEach(button -> button.active = false);
        PacketDistributor.sendToServer(new DialogPayloads.Answer(page.number(), answer));
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        int number = key - GLFW.GLFW_KEY_1;
        if (number >= 0 && number < answers.size()) {
            if (answers.get(number).active) answers.get(number).onPress();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** The player pressed Escape. */
    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new DialogPayloads.Answer(page.number(), -1));
        super.onClose();
    }

    private int maxScroll() { return Math.max(0, lines.size() * LINE - textHeight); }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - (int) (scrollY * LINE * 2), 0, maxScroll());
        return true;
    }

    /** Only a box at the bottom, so you can still see who you're talking to. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int bottom = height - 10;
        graphics.fill(left, top, left + boxWidth, bottom, 0xD0101018);
        graphics.renderOutline(left, top, boxWidth, bottom - top, 0xFF5A5A70);
        graphics.drawString(font, title, left + PADDING, top + PADDING, NAME_COLOR);

        int textTop = top + PADDING + LINE + 4;
        graphics.enableScissor(left, textTop, left + boxWidth, textTop + textHeight);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), left + PADDING, textTop + i * LINE - scroll, 0xFFFFFFFF);
        }
        graphics.disableScissor();
        if (maxScroll() > 0) {
            int barHeight = Math.max(8, textHeight * textHeight / (lines.size() * LINE));
            int barTop = textTop + (textHeight - barHeight) * scroll / maxScroll();
            graphics.fill(left + boxWidth - 5, barTop, left + boxWidth - 3, barTop + barHeight, 0xFF9090A0);
        }
    }

    @Override
    protected void setInitialFocus() {
        // Nothing selected at first, so Space (which you may be holding to jump) doesn't pick an answer.
    }

    /** In singleplayer a paused game couldn't answer. */
    @Override
    public boolean isPauseScreen() { return false; }
}
