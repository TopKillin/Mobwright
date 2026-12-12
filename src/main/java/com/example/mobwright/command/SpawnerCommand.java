package com.example.mobwright.command;

import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.spawner.PlacedSpawners;
import com.example.mobwright.spawner.SpawnerDefinition;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;

/** /mobwright spawner place, remove and list. */
final class SpawnerCommand {
    private static final int REMOVE_RANGE = 16;

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("spawner")
                .then(Commands.literal("place")
                        .then(Commands.argument("spawner", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Mobs.spawners().keySet(), builder))
                                .executes(context -> place(context, BlockPos.containing(context.getSource().getPosition())))
                                .then(Commands.argument("position", BlockPosArgument.blockPos())
                                        .executes(context -> place(context, BlockPosArgument.getLoadedBlockPos(context, "position"))))))
                .then(Commands.literal("remove").executes(SpawnerCommand::remove))
                .then(Commands.literal("list").executes(SpawnerCommand::list));
    }

    private static int place(CommandContext<CommandSourceStack> context, BlockPos pos) {
        CommandSourceStack source = context.getSource();
        String id = StringArgumentType.getString(context, "spawner");
        if (!Mobs.spawners().containsKey(id)) {
            source.sendFailure(Component.literal("There is no spawner called '" + id + "'."
                    + Suggest.closest(id, Mobs.spawners().keySet()) + " They are in config/mobwright/spawners"));
            return 0;
        }
        if (!PlacedSpawners.of(source.getLevel()).place(id, pos)) {
            source.sendFailure(Component.literal("There is already a spawner here. Move a block, or use /mobwright spawner remove"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Placed " + id + " at " + pos.toShortString() + ". You can't see it, but it's there."), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        PlacedSpawners.Spot removed = PlacedSpawners.of(source.getLevel())
                .removeNearest(BlockPos.containing(source.getPosition()), REMOVE_RANGE);
        if (removed == null) {
            source.sendFailure(Component.literal("There is no spawner within " + REMOVE_RANGE + " blocks. See /mobwright spawner list"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Removed " + removed.id + " at " + removed.pos.toShortString()
                + (removed.aliveCount() > 0 ? ". Its mobs are still there." : ".")), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        MutableComponent message = Component.literal("Spawners (click to go there):").withStyle(ChatFormatting.GRAY);
        int count = 0;
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (PlacedSpawners.Spot spot : PlacedSpawners.of(level).spots()) {
                message.append(describe(level, spot));
                count++;
            }
        }
        if (count == 0) {
            source.sendSuccess(() -> Component.literal("No spawners placed in this world. Try /mobwright spawner place"), false);
            return 0;
        }
        source.sendSuccess(() -> message, false);
        return count;
    }

    private static Component describe(ServerLevel level, PlacedSpawners.Spot spot) {
        SpawnerDefinition definition = Mobs.spawners().get(spot.id);
        String status;
        if (definition == null) {
            status = "not in the files any more, so it does nothing";
        } else {
            status = spot.aliveCount() + "/" + definition.maxAlive() + " alive";
            long wait = (spot.readyAt() - level.getGameTime() + 19) / 20;
            if (spot.aliveCount() < definition.maxAlive()) status += wait > 0 ? ", next in " + wait + "s" : ", ready";
        }
        String dimension = level.dimension().location().toString();
        String command = "/execute in " + dimension + " run tp @s " + spot.pos.getX() + " " + spot.pos.getY() + " " + spot.pos.getZ();
        return Component.literal("\n " + spot.id).withStyle(style -> style
                        .withColor(definition == null ? ChatFormatting.RED : ChatFormatting.WHITE)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))))
                .append(Component.literal("  " + spot.pos.toShortString() + " in " + level.dimension().location().getPath() + ", " + status)
                        .withStyle(ChatFormatting.DARK_GRAY));
    }

    private SpawnerCommand() {}
}
