package com.example.mobwright.item;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModComponents;
import com.example.mobwright.mob.HealthLoss;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/** Listens to what happens in the game and passes it on to the skills of the items people hold and wear. Mobs can use them too. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
final class ItemEvents {
    private static final int REFRESH_TICKS = 20;

    /** The items these answers are about. After a reload it's another map, and then we look again. */
    private static Map<String, ItemDefinition> known = Map.of();
    private static boolean anyTimers;

    /** Skills of everything that's in its own slot right now. */
    private static void fire(LivingEntity user, Trigger trigger, @Nullable LivingEntity other) {
        if (Mobs.items().isEmpty()) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemDefinition item = CustomItems.definitionOf(user.getItemBySlot(slot));
            if (item == null || item.slot() != slot) continue;
            for (Skill skill : item.skills()) {
                if (skill.trigger() != trigger) continue;
                if (trigger != Trigger.TIMER || user.tickCount % skill.every() == 0) SkillRunner.start(user, skill, other);
            }
        }
    }

    @SubscribeEvent
    static void onDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || HealthLoss.from(event) <= 0) return;
        LivingEntity attacker = event.getSource().getEntity() instanceof LivingEntity living && living != victim ? living : null;
        // Damage from a skill doesn't count as a hit, or a sword that does extra damage would never stop.
        if (attacker != null && !SkillRunner.isActing(attacker)) fire(attacker, Trigger.ATTACK, victim);
        if (victim.getHealth() > 0) fire(victim, Trigger.HURT, attacker);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && event.getSource().getEntity() instanceof LivingEntity winner && winner != event.getEntity()) {
            fire(winner, Trigger.KILL, event.getEntity());
        }
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (event.getEntity().level().isClientSide || !(event.getEntity() instanceof LivingEntity user) || !user.isAlive()) return;
        if (known != Mobs.items()) {
            known = Mobs.items();
            anyTimers = known.values().stream().anyMatch(item -> item.hasSkill(Trigger.TIMER));
        }
        if (anyTimers && !user.isSpectator()) fire(user, Trigger.TIMER, null);
        if (user instanceof Player player && user.tickCount % REFRESH_TICKS == 0) CustomItems.refresh(player);
    }

    // ------------------------------------------------------------------ using

    private static boolean isUsable(ItemStack stack) {
        CustomItems.Tag tag = stack.get(ModComponents.ITEM.get());
        return tag != null && tag.usable();
    }

    /** Runs on both sides. The player's game has to know that the item won't do what it normally does, like being thrown. */
    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (!isUsable(event.getItemStack())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        ItemDefinition item = CustomItems.definitionOf(event.getItemStack());
        if (event.getLevel().isClientSide || item == null || event.getEntity().isSpectator()) return;
        use(event.getEntity(), item, event.getItemStack().getHoverName());
    }

    static void use(Player player, ItemDefinition item, Component name) {
        List<Skill> skills = item.skills().stream().filter(skill -> skill.trigger() == Trigger.USE).toList();
        long wait = skills.stream().mapToLong(skill -> SkillRunner.cooldownLeft(player, skill)).min().orElse(0);
        for (Skill skill : skills) SkillRunner.start(player, skill, null); // those that aren't ready do nothing
        // Holding the button down for a moment shouldn't give messages all the time.
        if (wait > 10) player.displayClientMessage(Component.empty().append(name).append(": " + (wait + 19) / 20 + "s"), true);
    }

    /**
     * Doors and chests still open, but the item itself doesn't get placed and doesn't plough the ground.
     * Custom items that are really blocks can't be placed at all, because you'd get a normal one back.
     */
    @SubscribeEvent
    static void onUseOnBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (isUsable(stack) || stack.has(ModComponents.ITEM.get()) && stack.getItem() instanceof BlockItem) event.setUseItem(TriState.FALSE);
    }

    @SubscribeEvent
    static void onConsumed(LivingEntityUseItemEvent.Finish event) {
        LivingEntity user = event.getEntity();
        ItemDefinition item = user.level().isClientSide ? null : CustomItems.definitionOf(event.getItem());
        if (item == null) return;
        for (Skill skill : item.skills()) {
            if (skill.trigger() == Trigger.CONSUME) SkillRunner.start(user, skill, null);
        }
    }

    private ItemEvents() {}
}
