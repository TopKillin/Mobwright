package com.example.mobwright.mob;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Listens to what happens in the game and passes it on to the custom mobs. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class MobEvents {

    // ------------------------------------------------------------------ loading

    /**
     * Before any chunk loads, so mobs saved in the world find their definition right away.
     * Last in line, so MagicSpells has loaded its spells by the time we check cast-spell.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        Mobs.reload(event.getServer());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        Mobs.clear();
    }

    /** Most people don't read the log, so tell admins in chat when something in the files is wrong. */
    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        int problems = Mobs.lastLoad().problems().size();
        if (problems > 0 && event.getEntity() instanceof ServerPlayer player && player.hasPermissions(2)) {
            player.sendSystemMessage(Component.literal("Mobwright found " + problems + (problems == 1 ? " problem" : " problems")
                    + " in your files. Type /mobwright reload to see what's wrong.").withStyle(ChatFormatting.YELLOW));
        }
    }

    @SubscribeEvent
    static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof Mob mob && Mobs.dataOf(mob) != null) {
            Mobs.prepare(mob);
        }
    }

    // ------------------------------------------------------------------ skills

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || !mob.isAlive()) return;
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition == null) return;
        if (definition.fireProof()) mob.clearFire();
        if (definition.bossBar() != null) BossBars.track(mob, definition.bossBar());
        LivingEntity target = mob.getTarget();
        Trigger change = Mobs.dataOf(mob).updateFight(target != null && target.isAlive());
        if (change != null) SkillRunner.fire(mob, change, target);
        SkillRunner.tickTimers(mob, definition);
    }

    @SubscribeEvent
    static void onDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0) return;
        LivingEntity attacker = event.getSource().getEntity() instanceof LivingEntity living ? living : null;
        if (attacker instanceof Mob mob && attacker != victim && !SkillRunner.isActing(mob)) {
            SkillRunner.fire(mob, Trigger.ATTACK, victim);
        }
        // If this hit killed it, the death skills take over.
        if (victim instanceof Mob mob && victim.getHealth() > 0) {
            SkillRunner.fire(mob, Trigger.HURT, attacker == victim ? null : attacker);
        }
    }

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && event.getEntity() instanceof Mob mob) {
            MobDefinition definition = Mobs.definitionOf(mob);
            if (definition != null && definition.fireProof()) event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide && event.getHand() == InteractionHand.MAIN_HAND && event.getTarget() instanceof Mob mob) {
            SkillRunner.fire(mob, Trigger.INTERACT, event.getEntity());
        }
    }

    /** Last in line, so this only counts deaths that no other mod prevented. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getSource().getEntity() instanceof Mob winner && winner != event.getEntity()) {
            SkillRunner.fire(winner, Trigger.KILL, event.getEntity());
        }
        if (!(event.getEntity() instanceof Mob mob) || mob.isRemoved()) return;
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition == null) return;
        if (!definition.keepNormalDrops()) mob.lootTable = BuiltInLootTables.EMPTY;
        LivingEntity killer = event.getSource().getEntity() instanceof LivingEntity living && living != mob ? living : mob.getKillCredit();
        SkillRunner.fire(mob, Trigger.DEATH, killer);
    }

    // ------------------------------------------------------------------ drops

    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition == null || definition.drops() == null) return;
        if (!mob.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        for (MobDefinition.Drop drop : definition.drops()) {
            if (mob.getRandom().nextDouble() >= drop.chance()) continue;
            int left = drop.amount().roll(mob.getRandom());
            while (left > 0) {
                ItemStack stack = drop.item().copyWithCount(Math.min(left, drop.item().getMaxStackSize()));
                left -= stack.getCount();
                ItemEntity item = new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), stack);
                item.setDefaultPickUpDelay();
                event.getDrops().add(item);
            }
        }
    }

    /** The game only calls this when a player was involved in the kill, same as for normal mobs. */
    @SubscribeEvent
    static void onExperience(LivingExperienceDropEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        MobDefinition definition = Mobs.definitionOf(mob);
        if (definition != null && definition.xp() != null) {
            event.setDroppedExperience(definition.xp().roll(mob.getRandom()));
        }
    }

    // ------------------------------------------------------------------ staying itself

    /** A custom zombie that drowns would turn into a plain drowned and lose everything that makes it special. */
    @SubscribeEvent
    static void onConversion(LivingConversionEvent.Pre event) {
        if (event.getEntity() instanceof Mob mob && Mobs.definitionOf(mob) != null) event.setCanceled(true);
    }

    private MobEvents() {}
}
