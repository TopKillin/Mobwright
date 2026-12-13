package com.example.mobwright.editor;

import com.example.mobwright.ModComponents;
import com.example.mobwright.ModItems;
import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.Problems;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.EditorPayloads;
import com.example.mobwright.npc.Disguise;
import com.example.mobwright.npc.NpcDefinition;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The server's side of the manager: the screen with all mobs and NPCs, and what its buttons do. */
public final class Manager {
    /** The order in which equipment is sent. */
    public static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    /** Shows the manager, or tells the player why not. */
    public static void open(ServerPlayer player) {
        if (!Editing.mayEdit(player)) {
            player.displayClientMessage(Component.literal("Only admins can use this. In your own world, allow commands first"), true);
            return;
        }
        long mistakes = Mobs.lastLoad().problems().stream().filter(Problems.Problem::blocking).count();
        show(player, true, mistakes == 0 ? "" : (mistakes == 1 ? "There is a mistake" : "There are " + mistakes + " mistakes")
                + " in your files, so something may be missing here. Type /mobwright reload to see more", mistakes == 0);
    }

    /** @param open false if it should only be updated, in case it's still open */
    private static void show(ServerPlayer player, boolean open, String message, boolean good) {
        PacketDistributor.sendToPlayer(player, new EditorPayloads.Manager(open, message, good, entries()));
    }

    static List<EditorPayloads.Entry> entries() {
        List<EditorPayloads.Entry> entries = new ArrayList<>();
        new TreeMap<>(Mobs.definitions()).forEach((id, mob) -> entries.add(new EditorPayloads.Entry(EntryKind.MOB, id, nameOf(mob), mob.file(),
                EntityType.getKey(mob.base()).toString(), mob.model().model(), "", "", false, gear(mob.equipment()))));
        new TreeMap<>(Mobs.npcs()).forEach((id, npc) -> entries.add(new EditorPayloads.Entry(EntryKind.NPC, id, npc.name(), npc.file(),
                npc.looksLike() == null ? "" : EntityType.getKey(npc.looksLike()).toString(), npc.model().model(),
                npc.skin(), npc.playerSkin(), npc.slim(), gear(npc.equipment()))));
        return entries;
    }

    private static Component nameOf(MobDefinition mob) { return mob.name() == null ? mob.base().getDescription() : mob.name(); }

    private static List<ItemStack> gear(@Nullable Map<EquipmentSlot, ItemStack> equipment) {
        return equipment == null ? List.of() : GEAR.stream().map(slot -> equipment.getOrDefault(slot, ItemStack.EMPTY)).toList();
    }

    /** A button was pressed. */
    public static void act(ServerPlayer player, EditorPayloads.Act act) {
        if (!Editing.mayEdit(player)) return;
        EntryKind kind = act.kind();
        String id = act.id();
        switch (act.action()) {
            case SHOW -> show(player, false, "", true);
            case EDIT -> Editing.open(player, kind, id);
            case PLACE -> {
                String problem = place(player.serverLevel(), kind, id, player.position(), player.getYRot() + 180);
                show(player, false, problem.isEmpty() ? "Placed " + id + " where you stand" : problem, problem.isEmpty());
            }
            case PICK -> {
                if (!kind.ids().contains(id)) return;
                ItemStack wand = wandOf(player);
                if (wand == null) {
                    wand = new ItemStack(ModItems.WAND.get());
                    wand.set(ModComponents.PICKED.get(), new Picked(kind, id));
                    ItemHandlerHelper.giveItemToPlayer(player, wand);
                } else {
                    wand.set(ModComponents.PICKED.get(), new Picked(kind, id));
                }
                player.displayClientMessage(Component.literal("Right-click the ground with the wand to place ").append(id), true);
            }
            case CREATE -> made(player, kind, id, Editing.create(kind, id, shorten(act.other()), player.registryAccess()));
            case COPY -> made(player, kind, act.other(), Editing.copy(kind, id, act.other(), player.registryAccess()));
            case DELETE -> {
                List<String> problems = Editing.delete(kind, id);
                if (problems.isEmpty()) {
                    Mobs.reload(player.server);
                    MobwrightMod.LOGGER.info("{} deleted the {} {}", player.getGameProfile().getName(), kind.label(), id);
                }
                show(player, false, problems.isEmpty() ? "Deleted " + id + ". Its text is kept in config/mobwright/deleted" : problems.getFirst(), problems.isEmpty());
            }
        }
    }

    private static void made(ServerPlayer player, EntryKind kind, String id, List<String> problems) {
        if (!problems.isEmpty()) {
            show(player, false, String.join("\n", problems), false);
            return;
        }
        Mobs.reload(player.server);
        // Most people want to place what they just made.
        ItemStack wand = wandOf(player);
        if (wand != null) wand.set(ModComponents.PICKED.get(), new Picked(kind, id));
        show(player, false, "", true);
        Editing.open(player, kind, id);
    }

    /** "zombie" is easier to read than "minecraft:zombie". */
    private static String shorten(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && key.getNamespace().equals("minecraft") ? key.getPath() : id;
    }

    /** The wand in the player's hand, or else the first one in the inventory. */
    @Nullable
    private static ItemStack wandOf(ServerPlayer player) {
        for (ItemStack held : player.getHandSlots()) {
            if (held.is(ModItems.WAND.get())) return held;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ModItems.WAND.get())) return stack;
        }
        return null;
    }

    /** Returns what went wrong, or an empty text. */
    static String place(ServerLevel level, EntryKind kind, String id, Vec3 position, float yaw) {
        NpcDefinition npc = kind == EntryKind.NPC ? Mobs.npcs().get(id) : null;
        MobDefinition mob = kind == EntryKind.MOB ? Mobs.definitions().get(id) : null;
        if (npc == null && mob == null) return "There is no " + kind.label() + " called '" + id + "' any more";
        if (mob != null && level.getDifficulty() == Difficulty.PEACEFUL && mob.base().getCategory() == MobCategory.MONSTER) {
            return "Monsters disappear right away on Peaceful. Try /difficulty easy first";
        }
        boolean placed = npc != null ? NpcEntity.place(level, npc, position, yaw) != null : Mobs.spawn(level, mob, position, yaw) != null;
        return placed ? "" : "The game wouldn't let '" + id + "' stand here";
    }

    /** The wand was used on an ordinary mob: the player can make their own version of it. */
    static void offerNew(ServerPlayer player, EntityType<?> base) {
        if (!Disguise.isPossible(base) || base == EntityType.ARMOR_STAND) return;
        PacketDistributor.sendToPlayer(player, new EditorPayloads.OfferNew(EntityType.getKey(base).toString()));
    }

    private Manager() {}
}
