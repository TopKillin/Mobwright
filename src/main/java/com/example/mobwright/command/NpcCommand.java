package com.example.mobwright.command;

import com.example.mobwright.ModEntities;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.editor.Editing;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.npc.NpcDefinition;
import com.example.mobwright.npc.NpcEntity;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** /mobwright npc create, place, edit, remove and list. */
final class NpcCommand {
    private static final int REMOVE_RANGE = 6;

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("npc")
                .then(Commands.literal("create").then(Commands.argument("id", StringArgumentType.word()).executes(NpcCommand::create)))
                .then(Commands.literal("place").then(existing().executes(NpcCommand::place)))
                .then(Commands.literal("edit").then(existing().executes(NpcCommand::edit)))
                .then(Commands.literal("remove").executes(NpcCommand::remove))
                .then(Commands.literal("list").executes(NpcCommand::list));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> existing() {
        return Commands.argument("id", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Mobs.npcs().keySet(), builder));
    }

    private static int create(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String id = StringArgumentType.getString(context, "id");
        List<String> problems = Editing.create(EntryKind.NPC, id, "", source.registryAccess());
        if (!problems.isEmpty()) {
            source.sendFailure(Component.literal(String.join("\n", problems)));
            return 0;
        }
        Mobs.reload(source.getServer());
        NpcDefinition npc = find(context);
        if (npc == null || !put(source, npc)) return 0;
        Editing.open(player, EntryKind.NPC, id);
        return 1;
    }

    private static int place(CommandContext<CommandSourceStack> context) {
        NpcDefinition npc = find(context);
        if (npc == null || !put(context.getSource(), npc)) return 0;
        context.getSource().sendSuccess(() -> Component.literal("Placed ").append(npc.name()), true);
        return 1;
    }

    private static int edit(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        NpcDefinition npc = find(context);
        if (npc == null) return 0;
        Editing.open(player, EntryKind.NPC, npc.id());
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Vec3 position = source.getPosition();
        NpcEntity nearest = source.getLevel().getEntitiesOfClass(NpcEntity.class, AABB.ofSize(position, REMOVE_RANGE * 2, REMOVE_RANGE * 2, REMOVE_RANGE * 2))
                .stream().min(Comparator.comparingDouble(npc -> npc.distanceToSqr(position))).orElse(null);
        if (nearest == null) {
            source.sendFailure(Component.literal("There is no NPC within " + REMOVE_RANGE + " blocks"));
            return 0;
        }
        nearest.discard();
        source.sendSuccess(() -> Component.literal("Removed ").append(nearest.getDisplayName())
                .append(" from this spot. The file is still there: /mobwright npc place " + nearest.npcId()), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (Mobs.npcs().isEmpty()) {
            source.sendSuccess(() -> Component.literal("No NPCs yet. Make one with /mobwright npc create <id>"), false);
            return 0;
        }
        MutableComponent message = Component.literal("NPCs (click to place one where you stand):").withStyle(ChatFormatting.GRAY);
        new TreeMap<>(Mobs.npcs()).forEach((id, npc) -> {
            String command = "/mobwright npc place " + id;
            message.append(Component.literal("\n " + id).withStyle(style -> style.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command)))))
                    .append(Component.literal("  ").append(npc.name()))
                    .append(Component.literal("  " + npc.file()).withStyle(ChatFormatting.DARK_GRAY));
        });
        source.sendSuccess(() -> message, false);
        return Mobs.npcs().size();
    }

    /** The NPC named in the command. Null, after telling the player, if there's no such one. */
    @Nullable
    private static NpcDefinition find(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, "id");
        NpcDefinition npc = Mobs.npcs().get(id);
        if (npc == null) {
            context.getSource().sendFailure(Component.literal("There is no NPC called '" + id + "'."
                    + Suggest.closest(id, Mobs.npcs().keySet()) + " See /mobwright npc list"));
        }
        return npc;
    }

    /** Puts it where the player stands, facing the same way as the player. */
    private static boolean put(CommandSourceStack source, NpcDefinition npc) {
        if (NpcEntity.place(source.getLevel(), npc, source.getPosition(), source.getRotation().y) != null) return true;
        source.sendFailure(Component.literal("The game wouldn't let an NPC stand here"));
        return false;
    }

    private NpcCommand() {}
}
