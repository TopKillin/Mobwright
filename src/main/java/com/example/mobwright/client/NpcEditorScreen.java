package com.example.mobwright.client;

import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.Dialog;
import com.example.mobwright.npc.NpcDraft;
import com.example.mobwright.npc.Role;
import com.example.mobwright.work.Job;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** The NPC editor. */
final class NpcEditorScreen extends EditorScreen<NpcDraft> {
    private static final List<String> TABS = List.of("Look", "Gear", "Behaviour", "Role", "Dialog", "Skills");

    private static final int NEEDS_WIDTH = 34;

    private final List<String> factions;
    private int page;

    NpcEditorScreen(EditorPayloads.Open payload, ClientLevel level, @Nullable ManagerScreen back) {
        super(payload, new NpcDraft(payload.id(), payload.yaml()), level, back);
        this.factions = payload.factions();
    }

    @Override
    protected List<String> tabs() { return TABS; }

    @Override
    protected void initTab() {
        switch (TABS.get(tab)) {
            case "Look" -> initLook();
            case "Gear" -> gearRows();
            case "Behaviour" -> initBehaviour();
            case "Role" -> initRole();
            case "Dialog" -> initDialog();
            default -> skillRows();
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
        mobRow(6, "Looks like", "looks-like", "A player (use skin)", "Any mob in the game, also from other mods. If you chose a model, that one is used instead");
        textRow(7, "Size", "scale", "1", "1 is normal, 2 is twice as big");
        newFilesButton();
    }

    private void initBehaviour() {
        flagRow(0, "Looks at you", "look-at-players", true, "Turns its head to players nearby");
        textRow(1, "Wanders", "wander", "0", "How many blocks it walks around its place. Empty or 0: stands still");
        flagRow(2, "Can be hurt", "can-be-hurt", false, "If it dies, it's gone from that spot");
        textRow(3, "Health", "health", "20", "Normally 20, like a player");
        textRow(4, "Stays away", "keep-distance", "0", "For casting spells: how many blocks it stays from who it fights. Empty or 0: walks up and hits");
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
            firstRow = 0;
            rebuildWidgets();
        });
        switch (draft.role()) {
            case "guard" -> {
                roleRow(2, "Damage", "damage", "3", "Per hit or arrow. A sword adds its own damage");
                roleRow(3, "Range", "range", "16", "How many blocks around its place it protects");
                roleFlagRow(4, "Monsters", "monsters", "Also fights ordinary monsters, not just enemies of its faction");
                label("Give it a sword or bow under Gear", formX(), TOP + 5 * ROW + 6);
            }
            case "follower" -> {
                roleRow(2, "Price", "price", "free", "What it costs to hire, like 5 emerald");
                roleRow(3, "Minutes", "time", "20", "How long it stays with you. 0 is forever");
                roleFlagRow(4, "Fights", "fights", "Helps you in a fight");
                roleRow(5, "Damage", "damage", "3", "Per hit or arrow. A sword adds its own damage");
                needsRow(6, "Who can hire it");
            }
            case "trader" -> initTrades();
            case "worker" -> {
                label("Jobs", formX(), TOP + 2 * ROW + 6);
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
        boolean some = NeedsScreen.isUseful(draft.roleOptions());
        if (some) needsRow(3, "Who can buy");
        int right = some || draft.trades().stream().anyMatch(NeedsScreen::isUseful) ? 24 + NEEDS_WIDTH + 2 : 24;
        int itemWidth = (w - right) * 2 / 5;
        int priceWidth = (w - right - itemWidth) / 2;
        int headerY = TOP + (some ? 4 : 3) * ROW;
        label("For", x + itemWidth + 2, headerY + 4);
        label("And for", x + itemWidth + priceWidth + 4, headerY + 4);

        List<Map<String, Object>> trades = draft.trades();
        int rowsTop = headerY + 16;
        boolean scrolls = list(rowsTop, trades.size() + 1, (i, y) -> {
            if (i == trades.size()) {
                smallButton("Add trade", x, y, 80, "Something it sells. To let it buy things, sell emeralds for them", true, () -> {
                    draft.addTrade();
                    showEnd();
                });
                return;
            }
            Map<String, Object> trade = trades.get(i);
            textBox(x, y, itemWidth, NpcDraft.tradeItem(trade), 1000, "What the player gets, like 3 bread", value -> NpcDraft.setTradeItem(trade, value));
            textBox(x + itemWidth + 2, y, priceWidth, NpcDraft.price(trade, 0), 1000, "What it costs, like 1 emerald", value -> NpcDraft.setPrice(trade, 0, value));
            textBox(x + itemWidth + priceWidth + 4, y, priceWidth, NpcDraft.price(trade, 1), 1000, "Optional: a second item it costs", value -> NpcDraft.setPrice(trade, 1, value));
            if (right > 24) addRenderableWidget(NeedsScreen.button(this, trade, x + w - 20 - NEEDS_WIDTH, y, NEEDS_WIDTH));
            smallButton("x", x + w - 18, y, 18, "Remove this trade", true, () -> {
                draft.removeTrade(i);
                rebuildWidgets();
            });
        });
        label(scrolls ? "Sells (scroll)" : "Sells", x, headerY + 4);
    }

    private void initDialog() {
        int x = 8;
        int w = width - 16;
        if (draft.pages.isEmpty()) {
            label("This NPC doesn't say anything yet.", x, TOP + 6);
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
        label("Page " + (page + 1) + " of " + draft.pages.size(), x + 140, TOP + 6);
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
                Component.literal("What the NPC says. {player} becomes the player's name. Codes like %player:health% work too"), Component.literal("Text"));
        text.setCharacterLimit(4000);
        text.setValue(current.text);
        text.setValueListener(value -> current.text = value);
        addRenderableWidget(text);

        // The answers.
        int headerY = TOP + 74;
        int goToWidth = Math.min(100, w / 4);
        int commandWidth = Math.min(130, w / 4);
        boolean some = !NeedsScreen.classes.isEmpty() || current.answers.stream().anyMatch(answer -> NeedsScreen.isUseful(answer.options()));
        int textWidth = w - goToWidth - commandWidth - 28 - (some ? NEEDS_WIDTH + 2 : 0);
        int goToX = x + textWidth + 2;
        int commandX = goToX + goToWidth + 2;
        label("Answers", x, headerY + 4);
        label("Goes to", goToX, headerY + 4);
        label("Command", commandX, headerY + 4);

        int rowsTop = headerY + 16;
        int rows = current.answers.size() + (current.answers.size() < Dialog.MAX_ANSWERS ? 1 : 0); // one more for the "add" button
        boolean scrolls = list(rowsTop, rows, (i, y) -> {
            if (i == current.answers.size()) {
                smallButton("Add answer", x, y, 80, "Without answers there's only a Goodbye button", true, () -> {
                    current.answers.add(new NpcDraft.Answer());
                    showEnd();
                });
                return;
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
            if (some) addRenderableWidget(NeedsScreen.button(this, answer.options(), x + w - 22 - NEEDS_WIDTH, y, NEEDS_WIDTH));
            smallButton("x", x + w - 20, y, 20, "Remove this answer", true, () -> {
                current.answers.remove(answer);
                rebuildWidgets();
            });
        });
        if (scrolls) label("scroll for more", x + 50, headerY + 4);
    }

    private void goToPage(int number) {
        page = number;
        firstRow = 0;
        rebuildWidgets();
    }

    /** Only with Spellwright: a button to choose which classes and jobs the NPC's own job is for. */
    private void needsRow(int row, String label) {
        if (!NeedsScreen.isUseful(draft.roleOptions())) return;
        labelRow(row, label);
        addRenderableWidget(NeedsScreen.button(this, draft.roleOptions(), formX() + LABEL_WIDTH, TOP + row * ROW, formWidth() - LABEL_WIDTH));
    }

    private void roleRow(int row, String label, String key, String normally, String hint) {
        textRow(row, label, draft.roleText(key), normally, hint, value -> draft.setRoleText(key, value));
    }

    /** These are all "yes" unless the file says otherwise. */
    private void roleFlagRow(int row, String label, String key, String hint) {
        boolean off = List.of("false", "no", "off").contains(draft.roleText(key));
        flag(row, label, !off, hint, value -> draft.setRoleText(key, value ? "" : "false"));
    }

    @Override
    protected int belowPreview() { return tab == 0 ? 24 : TABS.get(tab).equals("Dialog") ? -1 : 0; }

    @Override
    protected String disguise() { return draft.text("looks-like"); }

    @Override
    protected void updatePreview() { preview.setLook(draft.text("skin"), draft.text("player-skin"), draft.flag("slim", false)); }
}
