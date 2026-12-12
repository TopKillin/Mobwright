package com.example.mobwright.command;

import com.example.mobwright.config.Suggest;
import com.example.mobwright.item.ItemDefinition;
import com.example.mobwright.mob.Mobs;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Collection;
import java.util.TreeMap;

/** /mobwright item give and list. */
final class ItemCommand {
    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("item")
                .then(Commands.literal("give")
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(Commands.argument("item", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(Mobs.items().keySet(), builder))
                                        .executes(context -> give(context, 1))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 640))
                                                .executes(context -> give(context, IntegerArgumentType.getInteger(context, "amount")))))))
                .then(Commands.literal("list").executes(ItemCommand::list));
    }

    private static int give(CommandContext<CommandSourceStack> context, int amount) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        String id = StringArgumentType.getString(context, "item");
        ItemDefinition item = Mobs.items().get(id);
        if (item == null) {
            context.getSource().sendFailure(Component.literal("There is no item called '" + id + "'."
                    + Suggest.closest(id, Mobs.items().keySet()) + " They are in config/mobwright/items"));
            return 0;
        }
        for (ServerPlayer player : players) {
            for (int left = amount; left > 0; ) {
                ItemStack stack = item.stack().copyWithCount(Math.min(left, item.stack().getMaxStackSize()));
                left -= stack.getCount();
                ItemHandlerHelper.giveItemToPlayer(player, stack);
            }
        }
        context.getSource().sendSuccess(() -> Component.literal("Gave " + (amount == 1 ? "" : amount + " ")).append(item.stack().getDisplayName())
                .append(" to ").append(players.size() == 1 ? players.iterator().next().getDisplayName() : Component.literal(players.size() + " players")), true);
        return players.size();
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (Mobs.items().isEmpty()) {
            source.sendSuccess(() -> Component.literal("No items loaded. Add some in config/mobwright/items"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Items (click to get one):").withStyle(ChatFormatting.GRAY);
        new TreeMap<>(Mobs.items()).forEach((id, item) -> {
            String command = "/mobwright item give @s " + id;
            message.append(Component.literal("\n " + id).withStyle(style -> style.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new HoverEvent.ItemStackInfo(item.stack())))))
                    .append(Component.literal("  " + item.file()).withStyle(ChatFormatting.DARK_GRAY));
        });
        source.sendSuccess(() -> message, false);
        return Mobs.items().size();
    }

    private ItemCommand() {}
}
