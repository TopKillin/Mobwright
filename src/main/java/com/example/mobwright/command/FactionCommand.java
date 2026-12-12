package com.example.mobwright.command;

import com.example.mobwright.config.Suggest;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.mob.Mobs;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/** /mobwright reputation: everyone can look at their own. Admins can look at and change other people's. */
final class FactionCommand {
    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("reputation")
                .executes(context -> show(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.players())
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> show(context.getSource(), EntityArgument.getPlayer(context, "player")))
                        .then(Commands.literal("set").then(faction().then(
                                Commands.argument("value", IntegerArgumentType.integer(Faction.MIN, Faction.MAX))
                                        .executes(context -> change(context, false)))))
                        .then(Commands.literal("add").then(faction().then(
                                Commands.argument("value", IntegerArgumentType.integer(-200, 200))
                                        .executes(context -> change(context, true))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> faction() {
        return Commands.argument("faction", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Mobs.factions().keySet(), builder));
    }

    private static int show(CommandSourceStack source, ServerPlayer player) {
        if (Mobs.factions().isEmpty()) {
            source.sendSuccess(() -> Component.literal("There are no factions. Add some in config/mobwright/factions"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Reputation of ").append(player.getDisplayName()).append(":").withStyle(ChatFormatting.GRAY);
        for (Faction faction : new TreeMap<>(Mobs.factions()).values()) {
            Faction.Standing standing = Factions.standing(player, faction);
            message.append("\n ").append(Component.empty().withStyle(ChatFormatting.WHITE).append(faction.name()))
                    .append(Component.literal("  " + Factions.reputation(player, faction) + " " + switch (standing) {
                        case HOSTILE -> "enemy";
                        case NEUTRAL -> "neutral";
                        case FRIENDLY -> "friend";
                    }).withStyle(switch (standing) {
                        case HOSTILE -> ChatFormatting.RED;
                        case NEUTRAL -> ChatFormatting.YELLOW;
                        case FRIENDLY -> ChatFormatting.GREEN;
                    }));
        }
        source.sendSuccess(() -> message, false);
        return Mobs.factions().size();
    }

    private static int change(CommandContext<CommandSourceStack> context, boolean add) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "player");
        String id = StringArgumentType.getString(context, "faction");
        int value = IntegerArgumentType.getInteger(context, "value");
        Faction faction = Mobs.factions().get(id);
        if (faction == null) {
            context.getSource().sendFailure(Component.literal("There is no faction called '" + id + "'." + Suggest.closest(id, Mobs.factions().keySet())));
            return 0;
        }
        for (ServerPlayer player : List.copyOf(players)) {
            int before = Factions.reputation(player, faction);
            Factions.change(player, faction, add ? value : value - before);
            context.getSource().sendSuccess(() -> Component.empty().append(player.getDisplayName()).append(" now has "
                    + Factions.reputation(player, faction) + " with ").append(faction.name()), true);
        }
        return players.size();
    }

    private FactionCommand() {}
}
