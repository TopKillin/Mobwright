package com.example.mobwright.command;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.spawner.SpawnerDefinition;
import com.example.mobwright.spawning.SpawnRule;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.GameRules;

import java.util.TreeMap;

/** /mobwright spawning: which spawn rules could do something where you stand, and why the others can't. */
final class SpawningCommand {
    static LiteralArgumentBuilder<CommandSourceStack> build() { return Commands.literal("spawning").executes(SpawningCommand::explain); }

    private static int explain(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (Mobs.spawnRules().isEmpty()) {
            source.sendSuccess(() -> Component.literal("No spawn rules loaded. Add some in config/mobwright/natural-spawns"), false);
            return 0;
        }
        BlockPos pos = BlockPos.containing(source.getPosition());
        MutableComponent message = Component.literal("Spawn rules, for this spot right now:").withStyle(ChatFormatting.GRAY);
        if (!source.getLevel().getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            message.append(Component.literal("\n Nothing spawns, because the game rule doMobSpawning is off").withStyle(ChatFormatting.RED));
        }
        int working = 0;
        for (SpawnRule rule : new TreeMap<>(Mobs.spawnRules()).values()) {
            String problem = null;
            for (SpawnerDefinition.Choice choice : rule.mobs()) {
                problem = rule.whyNot(source.getLevel(), pos, choice.mob());
                if (problem == null) break;
            }
            if (problem == null) working++;
            message.append(Component.literal("\n " + rule.id()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("  " + (problem == null ? "can spawn here" : problem)).withStyle(problem == null ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        source.sendSuccess(() -> message, false);
        return working;
    }

    private SpawningCommand() {}
}
