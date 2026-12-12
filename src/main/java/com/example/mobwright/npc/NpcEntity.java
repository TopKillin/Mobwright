package com.example.mobwright.npc;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.ModEntities;
import com.example.mobwright.mob.Mobs;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * An NPC in the world. It only remembers which NPC it is and where it belongs. Everything else comes from its
 * {@link NpcDefinition}, so changing the file changes all of them.
 */
public class NpcEntity extends PathfinderMob {
    // Synced to players' games, which don't have the NPC files.
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> PLAYER_SKIN = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> SLIM = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Component> TITLE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.COMPONENT);

    private String npcId = "";
    @Nullable private BlockPos home;
    private float homeYaw;

    public NpcEntity(EntityType<? extends NpcEntity> type, Level level) {
        super(type, level);
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, "");
        builder.define(PLAYER_SKIN, "");
        builder.define(SLIM, false);
        builder.define(TITLE, Component.empty());
    }

    public String skin() { return entityData.get(SKIN); }
    public String playerSkin() { return entityData.get(PLAYER_SKIN); }
    public boolean isSlim() { return entityData.get(SLIM); }
    /** Empty if it has none. */
    public Component title() { return entityData.get(TITLE); }

    public void setLook(String skin, String playerSkin, boolean slim) {
        entityData.set(SKIN, skin);
        entityData.set(PLAYER_SKIN, playerSkin);
        entityData.set(SLIM, slim);
    }

    // ------------------------------------------------------------------ which NPC it is

    public String npcId() { return npcId; }

    /** Null if its entry was deleted from the files. Then it keeps its name but does nothing. */
    @Nullable
    public NpcDefinition definition() { return Mobs.npcs().get(npcId); }

    /** Puts a new one in the world. Returns null if the game refused. */
    @Nullable
    public static NpcEntity place(ServerLevel level, NpcDefinition definition, Vec3 position, float yaw) {
        NpcEntity npc = new NpcEntity(ModEntities.NPC.get(), level);
        npc.npcId = definition.id();
        npc.moveTo(position.x, position.y, position.z, Mth.wrapDegrees(yaw), 0);
        npc.yHeadRot = npc.yBodyRot = npc.getYRot();
        npc.home = npc.blockPosition();
        npc.homeYaw = npc.getYRot();
        return level.addFreshEntity(npc) ? npc : null;
    }

    /** Makes it look and act like its file says. Called when it's loaded and after every change to the files. */
    public void refresh() {
        NpcDefinition npc = definition();
        if (npc == null) return;
        setCustomName(npc.name());
        setCustomNameVisible(true);
        entityData.set(TITLE, npc.title() == null ? Component.empty() : npc.title());
        setLook(npc.skin(), npc.playerSkin(), npc.slim());
        setData(ModAttachments.MODEL, npc.model() == null ? "" : npc.model());
        getAttribute(Attributes.SCALE).setBaseValue(npc.scale());
        if (getMaxHealth() != npc.health()) {
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(npc.health());
            setHealth(getMaxHealth());
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot != EquipmentSlot.BODY) setItemSlot(slot, npc.equipment().getOrDefault(slot, ItemStack.EMPTY).copy());
        }
        if (npc.wander() > 0 && home != null) restrictTo(home, npc.wander());
        else clearRestriction();
        if (npc.wander() == 0) getNavigation().stop();
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide) refresh();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Npc", npcId);
        if (home != null) tag.putLong("Home", home.asLong());
        tag.putFloat("HomeYaw", homeYaw);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        npcId = tag.getString("Npc");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        homeYaw = tag.getFloat("HomeYaw");
    }

    // ------------------------------------------------------------------ talking

    /** Comes before anything held in the hand, so a name tag or a lead can't be used on it. */
    @Override
    public InteractionResult interactAt(Player player, Vec3 point, InteractionHand hand) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer serverPlayer && isAlive()) {
            if (player.isSecondaryUseActive() && player.isCreative() && NpcEditing.mayEdit(serverPlayer)) {
                NpcEditing.open(serverPlayer, npcId);
            } else {
                Conversations.begin(serverPlayer, this);
            }
        }
        return InteractionResult.CONSUME;
    }

    // ------------------------------------------------------------------ behaviour

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new TalkGoal());
        goalSelector.addGoal(2, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() {
                NpcDefinition npc = definition();
                return npc != null && npc.wander() > 0 && super.canUse();
            }
        });
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8, 1) {
            @Override
            public boolean canUse() {
                NpcDefinition npc = definition();
                return npc != null && npc.lookAtPlayers() && super.canUse();
            }
        });
        goalSelector.addGoal(5, new FaceHomeGoal());
    }

    /** Stands still and looks at whoever it's talking to. */
    private class TalkGoal extends Goal {
        TalkGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() { return Conversations.listenerOf(NpcEntity.this) != null; }

        @Override
        public void start() { getNavigation().stop(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            ServerPlayer player = Conversations.listenerOf(NpcEntity.this);
            if (player != null) getLookControl().setLookAt(player, 30, 30);
        }
    }

    /** One that stands still turns back to how it was placed. */
    private class FaceHomeGoal extends Goal {
        FaceHomeGoal() { setFlags(EnumSet.of(Flag.LOOK)); }

        @Override
        public boolean canUse() {
            NpcDefinition npc = definition();
            return npc != null && npc.wander() == 0;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Vec3 ahead = getEyePosition().add(Vec3.directionFromRotation(0, homeYaw).scale(5));
            getLookControl().setLookAt(ahead.x, ahead.y, ahead.z, 10, 30);
        }
    }

    // ------------------------------------------------------------------ staying where it is

    private boolean canBeHurt() {
        NpcDefinition npc = definition();
        return npc != null && npc.canBeHurt();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        // Normally creative players can hurt anything. An NPC that can't be hurt shouldn't vanish because of a misclick.
        if (!canBeHurt() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && !canBeHurt()) clearFire();
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) { return !level().isClientSide && !canBeHurt(); }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean isPushedByFluid() { return false; }

    @Override
    public boolean canBeLeashed() { return false; }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean requiresCustomPersistence() { return true; }
}
