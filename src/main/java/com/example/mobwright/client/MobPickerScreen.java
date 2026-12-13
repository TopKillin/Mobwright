package com.example.mobwright.client;

import com.example.mobwright.ModEntities;
import com.example.mobwright.npc.Disguise;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Choose any mob in the game, also from other mods. */
final class MobPickerScreen extends Screen {
    private static final int PREVIEW_WIDTH = 110;
    private static final int GREY = 0xFF909098;

    /** @param id empty for "none" */
    private record Choice(String id, String name, String mod) {
        boolean fits(String search, String wantedMod) {
            if (!wantedMod.isEmpty() && !mod.equals(wantedMod)) return false;
            return (id + " " + name + " " + mod).toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT).strip());
        }
    }

    private final Screen back;
    @Nullable private final String none;
    private final Consumer<String> onChoose;
    private final List<Choice> choices = new ArrayList<>();
    private final List<String> mods;
    private final NpcEntity preview;
    private String chosen;
    private String search = "";
    private String mod = "";
    private MobList list;

    /**
     * @param current the id that's chosen now, or empty
     * @param none    the first choice, which means no mob at all. Null if there has to be one
     */
    MobPickerScreen(Screen back, ClientLevel level, String title, String current, @Nullable String none, Consumer<String> onChoose) {
        super(Component.literal(title));
        this.none = none;
        this.back = back;
        this.onChoose = onChoose;
        this.preview = new NpcEntity(ModEntities.NPC.get(), level);
        this.chosen = current.isBlank() ? "" : EntityType.byString(current).map(type -> EntityType.getKey(type).toString()).orElse("");
        for (EntityType<?> each : Disguise.all()) {
            if (none == null && each == EntityType.ARMOR_STAND) continue; // it can't do anything
            choices.add(new Choice(EntityType.getKey(each).toString(), each.getDescription().getString(), modName(EntityType.getKey(each).getNamespace())));
        }
        choices.sort(Comparator.comparing(Choice::mod, String.CASE_INSENSITIVE_ORDER).thenComparing(Choice::name, String.CASE_INSENSITIVE_ORDER));
        mods = choices.stream().map(Choice::mod).distinct().toList();
    }

    /** "Zombie" for minecraft:zombie. */
    static String nameOf(String id) {
        return id.isBlank() ? "mob" : EntityType.byString(id).map(type -> type.getDescription().getString()).orElse(id);
    }

    private static String modName(String namespace) {
        return ModList.get().getModContainerById(namespace).map(found -> found.getModInfo().getDisplayName()).orElse(namespace);
    }

    @Override
    protected void init() {
        int listWidth = width - PREVIEW_WIDTH - 24;
        EditBox box = new EditBox(font, 9, 9, listWidth / 2 - 4, 18, Component.literal("Search"));
        box.setHint(Component.literal("Search"));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            list.fill();
        });
        addRenderableWidget(box);
        setInitialFocus(box);
        List<String> values = new ArrayList<>(List.of(""));
        values.addAll(mods);
        addRenderableWidget(CycleButton.<String>builder(value -> Component.literal(value.isEmpty() ? "All mods" : value))
                .withValues(values).withInitialValue(mod).displayOnlyValue()
                .create(8 + listWidth / 2, 8, listWidth - listWidth / 2, 20, Component.literal("Mod"), (button, value) -> {
                    mod = value;
                    list.fill();
                }));
        list = addRenderableWidget(new MobList(listWidth));
        list.fill();
        int x = width - PREVIEW_WIDTH - 8;
        addRenderableWidget(Button.builder(Component.literal("Choose"), button -> choose()).bounds(x, height - 50, PREVIEW_WIDTH, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> onClose()).bounds(x, height - 28, PREVIEW_WIDTH, 20).build());
    }

    private void choose() {
        if (none == null && chosen.isEmpty()) return;
        onChoose.accept(chosen);
        onClose();
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        preview.setDisguise(LookPreviews.of(chosen));
        int left = width - PREVIEW_WIDTH - 8;
        EditorScreen.drawPreview(graphics, preview, left, 8, left + PREVIEW_WIDTH, height - 68, mouseX, mouseY);
        String id = font.plainSubstrByWidth(chosen.substring(chosen.indexOf(':') + 1), PREVIEW_WIDTH);
        graphics.drawCenteredString(font, id, left + PREVIEW_WIDTH / 2, height - 64, GREY);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private final class MobList extends ObjectSelectionList<MobList.Row> {
        MobList(int width) {
            super(Minecraft.getInstance(), width, MobPickerScreen.this.height - 42, 34, 14);
            setX(8);
        }

        @Override
        public int getRowWidth() { return width - 20; }

        @Override
        protected int getScrollbarPosition() { return getRight() - 6; }

        void fill() {
            clearEntries();
            setScrollAmount(0);
            if (none != null && search.isBlank() && mod.isEmpty()) addEntry(new Row(new Choice("", none, "")));
            choices.stream().filter(choice -> choice.fits(search, mod)).forEach(choice -> addEntry(new Row(choice)));
            for (Row row : List.copyOf(children())) {
                if (!row.choice.id.equals(chosen)) continue;
                setSelected(row);
                centerScrollOn(row);
            }
        }

        @Override
        public void setSelected(@Nullable Row row) {
            super.setSelected(row);
            if (row != null) chosen = row.choice.id;
        }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final Choice choice;
            private long lastClick;

            Row(Choice choice) { this.choice = choice; }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int rowWidth, int rowHeight, int mouseX, int mouseY,
                               boolean hovered, float partialTick) {
                graphics.drawString(font, choice.name, left + 2, top + 1, 0xFFFFFFFF);
                graphics.drawString(font, choice.mod, left + rowWidth - font.width(choice.mod) - 6, top + 1, GREY);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                MobList.this.setSelected(this);
                if (Util.getMillis() - lastClick < 300) choose();
                lastClick = Util.getMillis();
                return true;
            }

            @Override
            public Component getNarration() { return Component.literal(choice.name); }
        }
    }
}
