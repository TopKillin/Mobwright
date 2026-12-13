package com.example.mobwright.faction;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.faction.Faction.Standing;
import com.example.mobwright.mob.HealthLoss;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.Threat;
import com.example.mobwright.npc.NpcDefinition;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** Who belongs to which faction, who fights whom, and what players' deeds do to their reputation. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class Factions {
    private static final double HELP_RANGE = 16;

    /** The faction of a custom mob or NPC. Null for everything else, players included. */
    @Nullable
    public static Faction of(@Nullable Entity entity) {
        String id = null;
        if (entity instanceof NpcEntity npc) {
            NpcDefinition definition = npc.definition();
            if (definition != null) id = definition.faction();
        } else if (entity instanceof Mob mob) {
            MobDefinition definition = Mobs.definitionOf(mob);
            if (definition != null) id = definition.faction();
        }
        return id == null ? null : Mobs.factions().get(id);
    }

    /** It's enough if one of them lists the other. */
    public static boolean areEnemies(Faction one, Faction other) {
        return one.enemies().contains(other.id()) || other.enemies().contains(one.id());
    }

    public static boolean sameFaction(Entity one, Entity other) {
        Faction faction = of(one);
        return faction != null && faction == of(other);
    }

    /** True if this mob attacks that one on sight because of their factions. */
    public static boolean isHostile(Mob mob, LivingEntity target) {
        Faction own = of(mob);
        if (own == null) return false;
        if (target instanceof Player player) return standing(player, own) == Standing.HOSTILE;
        Faction other = of(target);
        return other != null && areEnemies(own, other);
    }

    // ------------------------------------------------------------------ reputation

    public static int reputation(Player player, Faction faction) {
        if (!player.hasData(ModAttachments.REPUTATION)) return faction.start();
        return player.getData(ModAttachments.REPUTATION).getOrDefault(faction.id(), faction.start());
    }

    public static Standing standing(Player player, Faction faction) {
        return faction.standingAt(reputation(player, faction));
    }

    /** Changes it and tells the player. */
    public static void change(ServerPlayer player, Faction faction, int amount) {
        int before = reputation(player, faction);
        set(player, faction, before + amount);
        int now = reputation(player, faction);
        if (now == before) return;
        player.displayClientMessage(Component.empty().append(faction.name())
                .append(Component.literal((now > before ? " +" : " ") + (now - before)).withStyle(now > before ? ChatFormatting.GREEN : ChatFormatting.RED))
                .append(Component.literal("  (" + now + ")").withStyle(ChatFormatting.GRAY)), true);

        Standing standing = faction.standingAt(now);
        if (standing == faction.standingAt(before)) return;
        player.sendSystemMessage(Component.empty().append(faction.name()).append(switch (standing) {
            case HOSTILE -> Component.literal(": you are their enemy now!").withStyle(ChatFormatting.RED);
            case NEUTRAL -> Component.literal(now > before ? ": they leave you alone now." : ": they don't see you as a friend any more.")
                    .withStyle(ChatFormatting.YELLOW);
            case FRIENDLY -> Component.literal(": you are their friend now!").withStyle(ChatFormatting.GREEN);
        }));
    }

    public static void set(ServerPlayer player, Faction faction, int reputation) {
        Map<String, Integer> all = new HashMap<>(player.getData(ModAttachments.REPUTATION));
        all.put(faction.id(), Mth.clamp(reputation, Faction.MIN, Faction.MAX));
        player.setData(ModAttachments.REPUTATION, all);
    }

    // ------------------------------------------------------------------ what happens in the world

    /** Keeps mobs with a faction from attacking each other, and players who did nothing wrong. A master and its minions are friends too. */
    @SubscribeEvent
    static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) return;
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || target == mob.getTarget()) return;
        Faction faction = of(mob);
        boolean peaceful = faction != null && target instanceof Player player && !(mob instanceof NpcEntity)
                && standing(player, faction) != Standing.HOSTILE && mob.getLastHurtByMob() != player && !Threat.everyone(mob).contains(player);
        if (peaceful || sameFaction(mob, target) || Minions.sameSide(mob, target)) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || HealthLoss.from(event) <= 0) return;
        Faction faction = of(victim);
        if (faction == null || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        if (sameFaction(victim, attacker)) return;
        if (attacker instanceof ServerPlayer player) change(player, faction, faction.onHurt());
        // Friends nearby act as if they were hit themselves, so those who can fight come to help.
        for (Mob friend : victim.level().getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(HELP_RANGE))) {
            if (friend != victim && friend.getTarget() == null && of(friend) == faction) friend.setLastHurtByMob(attacker);
        }
    }

    /** Last in line, so this only counts deaths that no other mod prevented. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Faction faction = victim.level().isClientSide ? null : of(victim);
        if (faction == null) return;
        Entity killer = event.getSource().getEntity() instanceof LivingEntity direct ? direct : victim.getKillCredit();
        if (!(killer instanceof ServerPlayer player)) return;
        change(player, faction, faction.onKill());
        for (Faction other : Mobs.factions().values()) {
            if (areEnemies(faction, other)) change(player, other, other.onEnemyKill());
        }
    }

    private Factions() {}
}
