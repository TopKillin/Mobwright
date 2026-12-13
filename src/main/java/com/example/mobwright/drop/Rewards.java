package com.example.mobwright.drop;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.mob.HealthLoss;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.skill.SkillContext;
import com.example.mobwright.skill.Trigger;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Who gets what when a custom mob dies.
 *
 * @param eachPlayer everyone who fought gets their own drops, which nobody else can pick up
 * @param minShare   what part of the damage a player must have done for that, from 0 to 1
 * @param showDamage tells everyone who fought how much they did
 */
public record Rewards(boolean eachPlayer, double minShare, boolean showDamage) {
    private static final int LINES = 5;

    public static Rewards parse(ConfigNode mob) {
        String who = mob.text("drops-for", "anyone");
        List<String> choices = List.of("anyone", "each-player");
        if (!choices.contains(who)) mob.get("drops-for").error("drops-for must be anyone or each-player." + Suggest.closest(who, choices));
        boolean eachPlayer = who.equals("each-player");
        if (mob.has("min-damage-share") && !eachPlayer) mob.get("min-damage-share").error("'min-damage-share' only works together with 'drops-for: each-player'");
        return new Rewards(eachPlayer, mob.chance("min-damage-share", 0), mob.bool("show-damage", false));
    }

    /** Adds the drops of a mob that just died. */
    public void drop(Mob mob, DropTable table, @Nullable LivingEntity killer, Collection<ItemEntity> into) {
        if (!eachPlayer) {
            table.roll(new SkillContext(mob, Trigger.DEATH, killer, 0), stack -> into.add(itemAt(mob, stack)));
            return;
        }
        for (Share share : shares(mob)) {
            if (share.part() < minShare) continue;
            table.roll(new SkillContext(mob, Trigger.DEATH, share.player(), 0), stack -> {
                ItemEntity item = itemAt(mob, stack);
                item.setTarget(share.player().getUUID());
                into.add(item);
            });
        }
    }

    private static ItemEntity itemAt(Mob mob, ItemStack stack) {
        ItemEntity item = new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), stack);
        item.setDefaultPickUpDelay();
        return item;
    }

    public void announce(Mob mob) {
        List<Share> shares = showDamage ? shares(mob) : List.of();
        if (shares.isEmpty()) return;
        MutableComponent message = Component.empty().append(mob.getDisplayName()).append(" was defeated!");
        for (int i = 0; i < Math.min(LINES, shares.size()); i++) {
            message.append(Component.literal("\n " + (i + 1) + ". ").withStyle(ChatFormatting.GRAY)).append(shares.get(i).player().getDisplayName())
                    .append(Component.literal("  " + Math.round(shares.get(i).part() * 100) + "%").withStyle(ChatFormatting.YELLOW));
        }
        for (Share share : shares) share.player().sendSystemMessage(message);
    }

    // ------------------------------------------------------------------ who did how much

    private static final Map<Mob, Map<UUID, Double>> DAMAGE = new WeakHashMap<>();

    /** @param part of all damage by players, from 0 to 1 */
    record Share(ServerPlayer player, double part) {}

    /** Everyone who hurt this mob and is still in this world, the one who did the most first. */
    static List<Share> shares(Mob mob) {
        Map<UUID, Double> damage = DAMAGE.getOrDefault(mob, Map.of());
        double total = damage.values().stream().mapToDouble(each -> each).sum();
        return damage.entrySet().stream()
                .filter(entry -> ((ServerLevel) mob.level()).getPlayerByUUID(entry.getKey()) instanceof ServerPlayer)
                .map(entry -> new Share((ServerPlayer) mob.level().getPlayerByUUID(entry.getKey()), entry.getValue() / total))
                .sorted((one, other) -> Double.compare(other.part(), one.part())).toList();
    }

    private static void remember(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || Mobs.dataOf(mob) == null) return;
        if (!(event.getSource().getEntity() instanceof Player player)) return;
        float damage = HealthLoss.from(event);
        if (damage <= 0) return;
        // One enormous hit shouldn't make everybody else's work look like nothing.
        DAMAGE.computeIfAbsent(mob, key -> new HashMap<>()).merge(player.getUUID(), (double) Math.min(damage, mob.getMaxHealth()), Double::sum);
    }

    @EventBusSubscriber(modid = MobwrightMod.MODID)
    static final class Listener {
        @SubscribeEvent
        static void onDamaged(LivingDamageEvent.Post event) { remember(event); }

        @SubscribeEvent
        static void onServerStopped(ServerStoppedEvent event) { DAMAGE.clear(); }
    }
}
