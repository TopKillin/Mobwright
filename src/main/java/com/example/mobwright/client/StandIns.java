package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.npc.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;

/**
 * Draws NPCs that look like another mob. For each of them there's a mob that isn't in the world. Right before drawing, it
 * gets the NPC's place and movements, and then the game draws it the way that kind of mob is always drawn.
 */
final class StandIns {
    private static final class StandIn {
        final CompoundTag look;
        @Nullable LivingEntity mob;
        /** What that mob carries if the NPC has nothing of its own. */
        final Map<EquipmentSlot, ItemStack> ownGear = new EnumMap<>(EquipmentSlot.class);
        int lastTick = -1;

        StandIn(CompoundTag look) { this.look = look; }
    }

    private static final Map<NpcEntity, StandIn> ALL = new WeakHashMap<>();
    private static final Set<String> REPORTED = new HashSet<>();

    /** Returns false if it can't be drawn. Then it needs its normal skin. */
    static boolean render(NpcEntity npc, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        CompoundTag look = npc.disguise();
        if (look.isEmpty()) return false;
        StandIn standIn = ALL.get(npc);
        if (standIn == null || standIn.look != look) {
            standIn = create(npc);
            ALL.put(npc, standIn);
        }
        LivingEntity mob = standIn.mob;
        if (mob == null) return false;
        try {
            copy(npc, standIn, mob);
            // Its own copy, so a mistake halfway in someone else's code can't mess up the rest of the screen.
            PoseStack own = new PoseStack();
            own.last().pose().set(pose.last().pose());
            own.last().normal().set(pose.last().normal());
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mob).render(mob, yaw, partialTick, own, buffers, light);
            return true;
        } catch (RuntimeException e) {
            report(npc, e);
            standIn.mob = null;
            return false;
        }
    }

    private static StandIn create(NpcEntity npc) {
        StandIn standIn = new StandIn(npc.disguise());
        try {
            Entity entity = EntityType.loadEntityRecursive(npc.disguise().copy(), npc.level(), Function.identity());
            if (entity instanceof LivingEntity mob) {
                standIn.mob = mob;
                for (EquipmentSlot slot : EquipmentSlot.values()) standIn.ownGear.put(slot, mob.getItemBySlot(slot));
            }
        } catch (RuntimeException e) {
            report(npc, e);
        }
        return standIn;
    }

    private static void report(NpcEntity npc, RuntimeException e) {
        String id = npc.disguise().getString("id");
        if (REPORTED.add(id)) MobwrightMod.LOGGER.error("Can't show an NPC as {}, so it gets a normal skin", id, e);
    }

    private static void copy(NpcEntity npc, StandIn standIn, LivingEntity mob) {
        mob.setPos(npc.position());
        mob.xo = npc.xo;
        mob.yo = npc.yo;
        mob.zo = npc.zo;
        mob.xOld = npc.xOld;
        mob.yOld = npc.yOld;
        mob.zOld = npc.zOld;
        mob.setYRot(npc.getYRot());
        mob.yRotO = npc.yRotO;
        mob.setXRot(npc.getXRot());
        mob.xRotO = npc.xRotO;
        mob.yBodyRot = npc.yBodyRot;
        mob.yBodyRotO = npc.yBodyRotO;
        mob.yHeadRot = npc.yHeadRot;
        mob.yHeadRotO = npc.yHeadRotO;
        mob.setDeltaMovement(npc.getDeltaMovement());
        mob.setOnGround(npc.onGround());
        mob.setInvisible(npc.isInvisible());
        mob.setPose(npc.getPose());
        mob.swinging = npc.swinging;
        mob.swingTime = npc.swingTime;
        mob.swingingArm = npc.swingingArm;
        mob.attackAnim = npc.attackAnim;
        mob.oAttackAnim = npc.oAttackAnim;
        mob.hurtTime = npc.hurtTime;
        mob.hurtDuration = npc.hurtDuration;
        mob.deathTime = npc.deathTime;
        if (mob instanceof Mob fighter) fighter.setAggressive(npc.isAggressive());
        if (mob.getAttribute(Attributes.SCALE) != null) mob.getAttribute(Attributes.SCALE).setBaseValue(npc.getScale());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack item = npc.getItemBySlot(slot);
            if (item.isEmpty()) item = standIn.ownGear.get(slot);
            if (mob.getItemBySlot(slot) != item) mob.setItemSlot(slot, item);
        }
        if (standIn.lastTick != npc.tickCount) {
            standIn.lastTick = npc.tickCount;
            mob.tickCount = npc.tickCount;
            mob.walkAnimation.update(npc.walkAnimation.speed(), 1);
        }
    }

    private StandIns() {}
}
