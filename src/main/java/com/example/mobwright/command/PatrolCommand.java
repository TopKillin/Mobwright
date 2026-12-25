package com.example.mobwright.command;

import com.example.mobwright.config.Suggest;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.patrol.Patrol;
import com.example.mobwright.patrol.Route;
import com.example.mobwright.patrol.Routes;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** /mobwright patrol add, wait, loop, assign, stop, remove and list. */
final class PatrolCommand {
    private static final int MOB_RANGE = 6;

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("patrol")
                .then(Commands.literal("add").then(route().executes(PatrolCommand::add)))
                .then(Commands.literal("wait").then(route().then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0, 600))
                        .executes(context -> {
                            double seconds = DoubleArgumentType.getDouble(context, "seconds");
                            return change(context, route -> route.withWait((int) Math.round(seconds * 20)),
                                    "They wait " + seconds + " seconds at every point of ");
                        }))))
                .then(Commands.literal("loop").then(route().then(Commands.argument("loop", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean loop = BoolArgumentType.getBool(context, "loop");
                            return change(context, route -> route.withLoop(loop), loop
                                    ? "After the last point they go straight to the first one of " : "They walk back the way they came on ");
                        }))))
                .then(Commands.literal("assign").then(route().executes(PatrolCommand::assign)))
                .then(Commands.literal("stop").executes(PatrolCommand::stop))
                .then(Commands.literal("remove").then(route().executes(PatrolCommand::remove)))
                .then(Commands.literal("list").executes(PatrolCommand::list));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> route() {
        return Commands.argument("route", StringArgumentType.word()).suggests((context, builder) ->
                SharedSuggestionProvider.suggest(Routes.of(context.getSource().getLevel()).all().keySet(), builder));
    }

    private static String name(CommandContext<CommandSourceStack> context) { return StringArgumentType.getString(context, "route"); }

    private static int add(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Routes routes = Routes.of(source.getLevel());
        String name = name(context);
        Route before = routes.get(name);
        BlockPos pos = BlockPos.containing(source.getPosition());
        Route now = (before == null ? Route.EMPTY : before).with(new Route.Point(pos, source.getRotation().y));
        routes.set(name, now);
        int count = now.points().size();
        source.sendSuccess(() -> Component.literal("Point " + count + " of " + name + " is at " + pos.toShortString()
                + ", looking the way you look." + (count == 1 ? " Add more, or keep one point for a guard post. Then use /mobwright patrol assign "
                + name + " next to a mob" : "")), true);
        return count;
    }

    private static int change(CommandContext<CommandSourceStack> context, UnaryOperator<Route> change, String message) {
        Routes routes = Routes.of(context.getSource().getLevel());
        String name = name(context);
        Route route = routes.get(name);
        if (route == null) return unknown(context.getSource(), name);
        routes.set(name, change.apply(route));
        context.getSource().sendSuccess(() -> Component.literal(message + name + "."), true);
        return 1;
    }

    private static int unknown(CommandSourceStack source, String name) {
        source.sendFailure(Component.literal("There is no route called '" + name + "' in this dimension."
                + Suggest.closest(name, Routes.of(source.getLevel()).all().keySet()) + " Make one with /mobwright patrol add"));
        return 0;
    }

    @Nullable
    private static Mob closest(CommandSourceStack source, Predicate<Mob> wanted) {
        return source.getLevel().getEntitiesOfClass(Mob.class, AABB.ofSize(source.getPosition(), MOB_RANGE * 2, MOB_RANGE * 2, MOB_RANGE * 2),
                        mob -> mob.isAlive() && wanted.test(mob) && mob.distanceToSqr(source.getPosition()) <= MOB_RANGE * MOB_RANGE)
                .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(source.getPosition()))).orElse(null);
    }

    private static int assign(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String name = name(context);
        if (Routes.of(source.getLevel()).get(name) == null) return unknown(source, name);
        Mob mob = closest(source, each -> true);
        if (mob == null) {
            source.sendFailure(Component.literal("There is no mob within " + MOB_RANGE + " blocks. Stand next to the one that should patrol"));
            return 0;
        }
        String problem = Patrol.whyNot(mob);
        if (problem != null) {
            source.sendFailure(mob.getDisplayName().copy().append(": " + problem));
            return 0;
        }
        Patrol.assign(mob, name);
        source.sendSuccess(() -> mob.getDisplayName().copy().append(" now walks " + name + "."), true);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Mob mob = closest(source, each -> each.hasData(ModAttachments.PATROL));
        if (mob == null) {
            source.sendFailure(Component.literal("There is no patrolling mob within " + MOB_RANGE + " blocks."));
            return 0;
        }
        Patrol.stop(mob);
        source.sendSuccess(() -> mob.getDisplayName().copy().append(" stopped patrolling."), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String name = name(context);
        if (!Routes.of(source.getLevel()).remove(name)) return unknown(source, name);
        source.sendSuccess(() -> Component.literal("Removed the route " + name + ". Mobs that walked it do what they normally do."), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        var routes = Routes.of(source.getLevel()).all();
        if (routes.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No patrol routes in this dimension. Try /mobwright patrol add"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Patrol routes in this dimension (click to go there):").withStyle(ChatFormatting.GRAY);
        routes.forEach((name, route) -> {
            BlockPos first = route.points().isEmpty() ? BlockPos.ZERO : route.points().getFirst().pos();
            String command = "/tp @s " + first.getX() + " " + first.getY() + " " + first.getZ();
            message.append(Component.literal("\n " + name).withStyle(style -> style.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))))
                    .append(Component.literal("  " + route.points().size() + (route.points().size() == 1 ? " point" : " points") + " from "
                            + first.toShortString() + ", waits " + route.pause() / 20.0 + "s" + (route.loop() ? ", loops" : ""))
                            .withStyle(ChatFormatting.DARK_GRAY));
        });
        source.sendSuccess(() -> message, false);
        return routes.size();
    }

    private PatrolCommand() {}
}
