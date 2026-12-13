package com.example.mobwright.editor;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModComponents;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;

/**
 * The tool for making mobs and NPCs. In the air it opens the manager, on the ground it places the one that was picked,
 * and on a mob or NPC it opens the editor.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class WandItem extends Item {
    public WandItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer admin) Manager.open(admin);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        Picked picked = context.getItemInHand().get(ModComponents.PICKED.get());
        if (picked == null || !Editing.mayEdit(player)) {
            Manager.open(player);
            return InteractionResult.CONSUME;
        }
        BlockPos free = context.getClickedPos().relative(context.getClickedFace());
        // On top of a slab or carpet, not inside it.
        double y = context.getClickedFace() == Direction.UP ? context.getClickLocation().y : free.getY();
        String problem = Manager.place(player.serverLevel(), picked.kind(), picked.id(), new Vec3(free.getX() + 0.5, y, free.getZ() + 0.5), player.getYRot() + 180);
        if (!problem.isEmpty()) player.displayClientMessage(Component.literal(problem).withStyle(ChatFormatting.RED), true);
        return InteractionResult.CONSUME;
    }

    /** An event, because mobs normally decide for themselves what a click on them does, and they come before the item. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onClick(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getItemStack().getItem() instanceof WandItem)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getEntity() instanceof ServerPlayer player) useOnMob(player, event.getTarget());
    }

    static void useOnMob(ServerPlayer player, Entity target) {
        if (!Editing.mayEdit(player)) {
            Manager.open(player); // says why not
            return;
        }
        boolean isNpc = target instanceof NpcEntity;
        boolean isOurs = isNpc || target instanceof Mob mob && Mobs.dataOf(mob) != null;
        if (player.isSecondaryUseActive()) {
            if (!isOurs) return;
            target.discard();
            player.displayClientMessage(Component.literal("Removed ").append(target.getDisplayName()).append(" from this spot. Its file is still there"), true);
        } else if (target instanceof NpcEntity npc) {
            Editing.open(player, EntryKind.NPC, npc.npcId());
        } else if (isOurs) {
            Editing.open(player, EntryKind.MOB, Mobs.dataOf((Mob) target).id());
        } else if (target instanceof Mob) {
            Manager.offerNew(player, target.getType());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Picked picked = stack.get(ModComponents.PICKED.get());
        if (picked != null) lines.add(Component.literal("Places: " + picked.id()).withStyle(ChatFormatting.GOLD));
        for (String line : List.of("Right-click the air: all mobs and NPCs", "Right-click one: edit it", "Shift + right-click one: remove it from the world",
                picked == null ? "Pick something in the list to place it" : "Right-click the ground: place it")) {
            lines.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }
    }
}
