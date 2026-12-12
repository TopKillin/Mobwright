package com.example.mobwright.command;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.Problems;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.MobLoader;
import com.example.mobwright.mob.Mobs;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.TreeMap;

/** /mobwright spawn, list and reload. The rest is in {@link ItemCommand}, {@link SpawnerCommand},
 * {@link SpawningCommand}, {@link NpcCommand}, {@link TaskCommand} and {@link FactionCommand}. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class MobwrightCommand {
    private static final int MAX_PROBLEMS_SHOWN = 10;

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        // Everyone may use "reputation". The rest is for admins.
        event.getDispatcher().register(Commands.literal("mobwright").then(FactionCommand.build()));
        LiteralArgumentBuilder<CommandSourceStack> admin = Commands.literal("mobwright")
                .then(Commands.literal("spawn")
                        .then(Commands.argument("mob", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Mobs.definitions().keySet(), builder))
                                .executes(context -> spawn(context, 1, context.getSource().getPosition()))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100))
                                        .executes(context -> spawn(context, IntegerArgumentType.getInteger(context, "amount"),
                                                context.getSource().getPosition()))
                                        .then(Commands.argument("position", Vec3Argument.vec3())
                                                .executes(context -> spawn(context, IntegerArgumentType.getInteger(context, "amount"),
                                                        Vec3Argument.getVec3(context, "position")))))))
                .then(ItemCommand.build())
                .then(SpawnerCommand.build())
                .then(SpawningCommand.build())
                .then(NpcCommand.build())
                .then(TaskCommand.build(event.getBuildContext()))
                .then(TaskCommand.buildBuilding())
                .then(Commands.literal("list").executes(MobwrightCommand::list))
                .then(Commands.literal("reload").executes(MobwrightCommand::reload));
        for (CommandNode<CommandSourceStack> node : admin.getArguments()) {
            event.getDispatcher().register(Commands.literal("mobwright").then(adminOnly((LiteralCommandNode<CommandSourceStack>) node)));
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> adminOnly(LiteralCommandNode<CommandSourceStack> node) {
        LiteralArgumentBuilder<CommandSourceStack> builder = node.createBuilder();
        node.getChildren().forEach(builder::then);
        return builder.requires(source -> source.hasPermission(2));
    }

    private static int spawn(CommandContext<CommandSourceStack> context, int amount, Vec3 position) {
        CommandSourceStack source = context.getSource();
        String id = StringArgumentType.getString(context, "mob");
        MobDefinition definition = Mobs.definitions().get(id);
        if (definition == null) {
            source.sendFailure(Component.literal("There is no mob called '" + id + "'."
                    + Suggest.closest(id, Mobs.definitions().keySet()) + " See /mobwright list"));
            return 0;
        }
        if (source.getLevel().getDifficulty() == Difficulty.PEACEFUL && definition.base().getCategory() == MobCategory.MONSTER) {
            source.sendFailure(Component.literal("Monsters disappear right away on Peaceful. Try /difficulty easy first."));
            return 0;
        }
        int spawned = 0;
        for (int i = 0; i < amount; i++) {
            if (Mobs.spawn(source.getLevel(), definition, position, source.getRotation().y + 180) != null) spawned++;
        }
        if (spawned == 0) {
            source.sendFailure(Component.literal("The game wouldn't let '" + id + "' spawn here."));
            return 0;
        }
        int total = spawned;
        source.sendSuccess(() -> Component.literal("Spawned " + (total == 1 ? "" : total + " ")).append(nameOf(definition)), true);
        return spawned;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (Mobs.definitions().isEmpty()) {
            source.sendSuccess(() -> Component.literal("No mobs loaded. Add some in config/mobwright/mobs"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Mobs (click to spawn):").withStyle(ChatFormatting.GRAY);
        new TreeMap<>(Mobs.definitions()).forEach((id, definition) -> {
            String command = "/mobwright spawn " + id;
            message.append(Component.literal("\n " + id).withStyle(style -> style
                            .withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command)))))
                    .append(Component.literal("  " + EntityType.getKey(definition.base()).getPath() + ", " + definition.file())
                            .withStyle(ChatFormatting.DARK_GRAY));
        });
        source.sendSuccess(() -> message, false);
        return Mobs.definitions().size();
    }

    private static String count(int amount, String what) { return amount + " " + what + (amount == 1 ? "" : "s"); }

    private static int reload(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        MobLoader.Result result = Mobs.reload(source.getServer());
        int count = result.mobs().size();
        source.sendSuccess(() -> Component.literal("Loaded " + count(count, "mob") + ", " + count(result.items().size(), "item") + ", "
                + count(result.skills().size(), "shared skill") + ", " + count(result.drops().size(), "drop table") + ", "
                + count(result.spawnRules().size(), "spawn rule") + ", "
                + count(result.spawners().size(), "spawner") + ", " + count(result.npcs().size(), "NPC") + " and "
                + count(result.factions().size(), "faction") + ". Changed a model or skin? Press F3+T too.").withStyle(ChatFormatting.GREEN), true);
        List<Problems.Problem> problems = result.problems();
        for (Problems.Problem problem : problems.subList(0, Math.min(MAX_PROBLEMS_SHOWN, problems.size()))) {
            source.sendSystemMessage(Component.literal(problem.toString())
                    .withStyle(problem.blocking() ? ChatFormatting.RED : ChatFormatting.YELLOW));
        }
        if (problems.size() > MAX_PROBLEMS_SHOWN) {
            source.sendSystemMessage(Component.literal("...and " + (problems.size() - MAX_PROBLEMS_SHOWN)
                    + " more. They are all in logs/latest.log").withStyle(ChatFormatting.RED));
        }
        if (!result.keptOld().isEmpty()) {
            source.sendSystemMessage(Component.literal("Still using the old version of: " + String.join(", ", result.keptOld()))
                    .withStyle(ChatFormatting.YELLOW));
        }
        return count;
    }

    private static Component nameOf(MobDefinition definition) {
        return definition.name() != null ? definition.name() : Component.literal(definition.id());
    }

    private MobwrightCommand() {}
}
