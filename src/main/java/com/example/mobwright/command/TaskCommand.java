package com.example.mobwright.command;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.work.BuildTask;
import com.example.mobwright.work.Buildings;
import com.example.mobwright.work.Task;
import com.example.mobwright.work.TaskBoard;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.List;

/** /mobwright task and /mobwright building. */
final class TaskCommand {
    static LiteralArgumentBuilder<CommandSourceStack> build(CommandBuildContext items) {
        return Commands.literal("task")
                .then(Commands.literal("build").then(Commands.argument("building", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(Buildings.names(), builder))
                        .executes(context -> addBuilding(context, below(context), 0, true))
                        .then(Commands.argument("turn", IntegerArgumentType.integer(0, 270))
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("0", "90", "180", "270"), builder))
                                .executes(context -> addBuilding(context, below(context), turn(context), true))
                                .then(Commands.argument("materials", BoolArgumentType.bool())
                                        .executes(context -> addBuilding(context, below(context), turn(context), BoolArgumentType.getBool(context, "materials")))
                                        .then(Commands.argument("position", BlockPosArgument.blockPos())
                                                .executes(context -> addBuilding(context, BlockPosArgument.getLoadedBlockPos(context, "position"), turn(context),
                                                        BoolArgumentType.getBool(context, "materials"))))))))
                .then(Commands.literal("dig").then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(TaskCommand::addDig))))
                .then(Commands.literal("bring").then(Commands.argument("item", ItemArgument.item(items))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000))
                                .then(Commands.argument("chest", BlockPosArgument.blockPos()).executes(TaskCommand::addBring)))))
                .then(Commands.literal("list").executes(TaskCommand::list))
                .then(Commands.literal("remove").then(Commands.argument("number", IntegerArgumentType.integer(1))
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                TaskBoard.of(context.getSource().getLevel()).tasks().stream().map(task -> "" + task.number()), builder))
                        .executes(TaskCommand::remove)));
    }

    static LiteralArgumentBuilder<CommandSourceStack> buildBuilding() {
        return Commands.literal("building")
                .then(Commands.literal("save").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(context -> save(context, false))
                                        .then(Commands.literal("replace").executes(context -> save(context, true)))))))
                .then(Commands.literal("list").executes(TaskCommand::listBuildings));
    }

    /** The ground under the player. */
    private static BlockPos below(CommandContext<CommandSourceStack> context) { return BlockPos.containing(context.getSource().getPosition()).below(); }

    private static int turn(CommandContext<CommandSourceStack> context) { return IntegerArgumentType.getInteger(context, "turn"); }

    private static int fail(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendFailure(Component.literal(message));
        return 0;
    }

    private static int add(CommandContext<CommandSourceStack> context, Task task) {
        ServerLevel level = context.getSource().getLevel();
        TaskBoard.of(level).add(task);
        context.getSource().sendSuccess(() -> Component.literal("Task " + task.number() + ": " + task.describe(level)), true);
        return task.number();
    }

    private static int addBuilding(CommandContext<CommandSourceStack> context, BlockPos pos, int degrees, boolean materials) {
        String building = StringArgumentType.getString(context, "building");
        if (degrees % 90 != 0) return fail(context, "It can be turned by 0, 90, 180 or 270 degrees");
        BuildTask task = new BuildTask(building, pos, BuildTask.turn(degrees), materials);
        if (task.box() == null) {
            return fail(context, "There is no building called '" + building + "', or its file is broken." + Suggest.closest(building, Buildings.names())
                    + " They are in config/mobwright/buildings");
        }
        task.showOutline(context.getSource().getLevel());
        return add(context, task);
    }

    /** Null if it's too big. Then the player knows. */
    @Nullable
    private static BoundingBox box(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BoundingBox box = BoundingBox.fromCorners(BlockPosArgument.getLoadedBlockPos(context, "from"), BlockPosArgument.getLoadedBlockPos(context, "to"));
        Vec3i length = box.getLength();
        if (Math.max(length.getX(), Math.max(length.getY(), length.getZ())) < Buildings.MAX_SIZE) return box;
        fail(context, "That's too big. It can be " + Buildings.MAX_SIZE + " blocks long, wide and high");
        return null;
    }

    private static int addDig(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BoundingBox box = box(context);
        return box == null ? 0 : add(context, new Task.Dig(box));
    }

    private static int addBring(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        return add(context, new Task.Bring(ItemArgument.getItem(context, "item").createItemStack(1, false), IntegerArgumentType.getInteger(context, "amount"),
                BlockPosArgument.getLoadedBlockPos(context, "chest")));
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        int number = IntegerArgumentType.getInteger(context, "number");
        Task removed = TaskBoard.of(context.getSource().getLevel()).remove(number);
        if (removed == null) return fail(context, "There is no task " + number + " in this world. See /mobwright task list");
        context.getSource().sendSuccess(() -> Component.literal("Removed task " + number), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        List<Task> tasks = TaskBoard.of(level).tasks();
        if (tasks.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal("There's nothing to do in this world. Try /mobwright task build"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Tasks (click to remove one):").withStyle(ChatFormatting.GRAY);
        for (Task task : tasks) {
            String command = "/mobwright task remove " + task.number();
            message.append(Component.literal("\n " + task.number() + ": " + task.describe(level)).withStyle(style -> style.withColor(ChatFormatting.WHITE)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command)))));
            if (task.problem() != null) message.append(Component.literal("  " + task.problem()).withStyle(ChatFormatting.YELLOW));
        }
        context.getSource().sendSuccess(() -> message, false);
        return tasks.size();
    }

    private static int save(CommandContext<CommandSourceStack> context, boolean replace) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "name");
        if (!Buildings.isGoodName(name)) return fail(context, "A name can only have small letters, numbers, _ and -");
        if (!replace && Buildings.names().contains(name)) return fail(context, "There is already a building called '" + name + "'. Put 'replace' at the end to save over it");
        BoundingBox box = box(context);
        if (box == null) return 0;
        try {
            Buildings.save(context.getSource().getLevel(), name, box);
        } catch (IOException e) {
            MobwrightMod.LOGGER.error("Couldn't save the building {}", name, e);
            return fail(context, "The file couldn't be written. There's more about it in logs/latest.log");
        }
        context.getSource().sendSuccess(() -> Component.literal("Saved " + name + ". Builders can make it with /mobwright task build " + name), true);
        return 1;
    }

    private static int listBuildings(CommandContext<CommandSourceStack> context) {
        List<String> names = Buildings.names();
        context.getSource().sendSuccess(() -> Component.literal(names.isEmpty() ? "No buildings yet. Save one with /mobwright building save"
                : "Buildings: " + String.join(", ", names)), false);
        return names.size();
    }

    private TaskCommand() {}
}
