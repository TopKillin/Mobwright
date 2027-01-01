package com.example.mobwright.npc;

import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** One player looking at a trader's goods, in the game's own trading screen. Several players can do that at once. */
final class Shop implements Merchant {
    private static final double MAX_DISTANCE = 8;

    private final NpcEntity npc;
    private final Role.Trader trader;
    @Nullable private Player customer;
    /** The trades this player gets to see, in the same order as the offers. */
    private final List<Role.Trade> trades;
    private final MerchantOffers offers = new MerchantOffers();
    /** See {@link Menu#quickMoveStack}. */
    private boolean quiet;

    Shop(NpcEntity npc, Role.Trader trader, ServerPlayer customer) {
        this.npc = npc;
        this.trader = trader;
        this.customer = customer;
        Faction faction = Factions.of(npc);
        int reputation = faction == null ? Faction.MAX : Factions.reputation(customer, faction);
        boolean friend = faction != null && Factions.standing(customer, faction) == Faction.Standing.FRIENDLY;
        this.trades = trader.trades().stream().filter(trade -> reputation >= trade.reputation() && trade.needs().areMet(customer)).toList();
        for (Role.Trade trade : trades) {
            List<ItemCost> price = trade.price().stream().map(Shop::cost).toList();
            MerchantOffer offer = new MerchantOffer(price.get(0), price.size() > 1 ? Optional.of(price.get(1)) : Optional.empty(),
                    trade.item().copy(), trade.stock(), 0, 0);
            if (friend) offer.setSpecialPriceDiff(-(int) (price.get(0).count() * trader.friendDiscount()));
            offers.add(offer);
        }
        updateStock();
    }

    private static ItemCost cost(ItemStack stack) {
        return new ItemCost(stack.getItemHolder(), stack.getCount(),
                DataComponentPredicate.allOf(stack.getComponentsPatch().split().added()));
    }

    static void open(ServerPlayer player, NpcEntity npc, Role.Trader trader) {
        Shop shop = new Shop(npc, trader, player);
        if (shop.offers.isEmpty()) {
            player.displayClientMessage(Component.empty().append(npc.getDisplayName()).append(" has nothing to sell you"), true);
            return;
        }
        OptionalInt window = player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new Menu(id, inventory, shop), npc.getDisplayName()));
        if (window.isPresent()) player.sendMerchantOffers(window.getAsInt(), shop.offers, 0, 0, false, false);
    }

    /** Someone who is looking at this NPC's goods, or null. */
    @Nullable
    static Player customerOf(NpcEntity npc) {
        for (Player player : npc.level().players()) {
            if (player.containerMenu instanceof Menu menu && menu.shop.npc == npc) return player;
        }
        return null;
    }

    private void updateStock() {
        for (int i = 0; i < trades.size(); i++) {
            MerchantOffer offer = offers.get(i);
            offer.resetUses();
            if (trades.get(i).stock() == Integer.MAX_VALUE) continue;
            int sold = npc.sold(trades.get(i).key());
            while (offer.getUses() < sold) offer.increaseUses();
        }
    }

    /** The player took something out of the result slot. The game has already taken the payment. */
    @Override
    public void notifyTrade(MerchantOffer offer) {
        int index = offers.indexOf(offer);
        if (index < 0 || trades.get(index).stock() == Integer.MAX_VALUE) return;
        npc.countSale(trades.get(index).key(), trader.restockTicks());
        updateStock();
        // Others in this shop can't buy the same last item.
        for (Player other : npc.level().players()) {
            if (other == customer || !(other instanceof ServerPlayer player) || !(player.containerMenu instanceof Menu menu) || menu.shop.npc != npc) continue;
            menu.shop.updateStock();
            menu.slotsChanged(player.getInventory());
            player.sendMerchantOffers(menu.containerId, menu.shop.offers, 0, 0, false, false);
        }
    }

    @Override public void setTradingPlayer(@Nullable Player player) { customer = player; }
    @Override @Nullable public Player getTradingPlayer() { return customer; }
    @Override public MerchantOffers getOffers() { return offers; }
    @Override public void overrideOffers(MerchantOffers offers) {}
    @Override public void notifyTradeUpdated(ItemStack stack) {}
    @Override public int getVillagerXp() { return 0; }
    @Override public void overrideXp(int xp) {}
    @Override public boolean showProgressBar() { return false; }
    @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.ITEM_PICKUP; }
    @Override public boolean isClientSide() { return quiet; }

    static final class Menu extends MerchantMenu {
        private final Shop shop;

        Menu(int id, Inventory inventory, Shop shop) {
            super(id, inventory, shop);
            this.shop = shop;
        }

        @Override
        public boolean stillValid(Player player) {
            return super.stillValid(player) && shop.npc.isAlive() && !shop.npc.isRemoved() && shop.npc.level() == player.level()
                    && player.distanceToSqr(shop.npc) <= MAX_DISTANCE * MAX_DISTANCE;
        }

        /** After a shift-click the game plays a sound at the merchant, but crashes if that isn't an entity itself. */
        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            shop.quiet = true;
            try {
                return super.quickMoveStack(player, slot);
            } finally {
                shop.quiet = false;
            }
        }
    }
}
