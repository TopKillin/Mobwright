package com.example.mobwright.npc;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.ModEntities;
import com.example.mobwright.editor.Editing;
import com.example.mobwright.editor.EntryKind;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.item.CustomItems;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import com.example.mobwright.work.WorkGoal;
import com.example.mobwright.work.Worker;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * An NPC in the world. It only remembers which NPC it is, where it belongs and how its job is going. Everything else comes from its
 * {@link NpcDefinition}, so changing the file changes all of them.
 */
public class NpcEntity extends PathfinderMob implements RangedAttackMob {
    // Synced to players' games, which don't have the NPC files.
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> PLAYER_SKIN = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> SLIM = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> DISGUISE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Component> TITLE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.COMPONENT);

    private String npcId = "";
    @Nullable private BlockPos home;
    private float homeYaw;

    // Traders: how often each thing was sold, and when everything is back in stock.
    private final Map<String, Integer> sold = new HashMap<>();
    private long restockAt;

    // Followers: who hired it and until when. 0 is forever.
    @Nullable private UUID bossId;
    private long hiredUntil;
    private boolean waiting;

    /** A job another mod gave it instead of the one in its file. Not saved: that mod gives it again after a restart. */
    @Nullable private Role roleOverride;

    /** Its phase and which skills it used. */
    private MobData memory = new MobData("");

    /** What it carries, even if it isn't a worker at the moment. Made in registerGoals, which runs before our own fields are set. */
    private Worker worker;

    public NpcEntity(EntityType<? extends NpcEntity> type, Level level) {
        super(type, level);
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, "");
        builder.define(PLAYER_SKIN, "");
        builder.define(SLIM, false);
        builder.define(DISGUISE, new CompoundTag());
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

    /** The mob it looks like, made by {@link Disguise}. Empty if it looks like a player. */
    public CompoundTag disguise() { return entityData.get(DISGUISE); }

    public void setDisguise(CompoundTag look) { entityData.set(DISGUISE, look); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> changed) {
        super.onSyncedDataUpdated(changed);
        if (DISGUISE.equals(changed)) refreshDimensions();
    }

    /** As big as the mob it looks like, so you can click all of it. */
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return disguise().isEmpty() ? super.getDefaultDimensions(pose) : Disguise.sizeOf(disguise());
    }

    public Worker worker() { return worker; }

    public MobData memory() { return memory; }

    // ------------------------------------------------------------------ which NPC it is

    public String npcId() { return npcId; }

    /** Null if its entry was deleted from the files. Then it keeps its name but does nothing. */
    @Nullable
    public NpcDefinition definition() { return Mobs.npcs().get(npcId); }

    @Nullable
    public Role role() {
        NpcDefinition npc = definition();
        if (npc == null) return null;
        return roleOverride != null ? roleOverride : npc.role();
    }

    /** The job another mod gave it, or null if it does what its file says. */
    @Nullable
    public Role roleOverride() { return roleOverride; }

    /**
     * Gives it another job than the one in its file, for mods that steer NPCs, like a director. Null gives it back its own.
     * While it has one, it keeps what it carries even if the new job isn't a worker's.
     */
    public void setRoleOverride(@Nullable Role role) {
        if (role == roleOverride) return;
        roleOverride = role;
        refresh();
    }

    /** Its goals, so other mods can add their own. */
    public GoalSelector goals() { return goalSelector; }

    @Nullable
    public BlockPos home() { return home; }

    /**
     * Gives it a new place, as if it had been put there: it walks over (or appears there, if it's more than 32 blocks
     * away) and stays near it from then on. For other mods, like Worldwright sending a guard to hold somewhere else.
     */
    public void setHome(BlockPos home) {
        this.home = home.immutable();
        NpcDefinition npc = definition();
        if (npc != null && role() instanceof Role.Guard guard) restrictTo(this.home, guard.range() + 4);
    }

    /** Puts a new one in the world. Returns null if the game refused. */
    @Nullable
    public static NpcEntity place(ServerLevel level, NpcDefinition definition, Vec3 position, float yaw) {
        NpcEntity npc = new NpcEntity(ModEntities.NPC.get(), level);
        npc.npcId = definition.id();
        npc.moveTo(position.x, position.y, position.z, Mth.wrapDegrees(yaw), 0);
        npc.yHeadRot = npc.yBodyRot = npc.getYRot();
        npc.home = npc.blockPosition();
        npc.homeYaw = npc.getYRot();
        if (!level.addFreshEntity(npc)) return null;
        SkillRunner.fire(npc, Trigger.SPAWN, null);
        return npc;
    }

    /** Makes it look and act like its file says. Called when it's loaded and after every change to the files. */
    public void refresh() {
        NpcDefinition npc = definition();
        if (npc == null) return;
        setCustomName(npc.name());
        setCustomNameVisible(true);
        entityData.set(TITLE, npc.title() == null ? Component.empty() : npc.title());
        setLook(npc.skin(), npc.playerSkin(), npc.slim());
        setData(ModAttachments.MODEL, npc.model());
        // Only when it changes, or it would choose other clothes every time.
        if (npc.looksLike() == null) setDisguise(new CompoundTag());
        else if (!Disguise.isOf(disguise(), npc.looksLike())) setDisguise(Disguise.create((ServerLevel) level(), npc.looksLike(), position()));
        getAttribute(Attributes.SCALE).setBaseValue(npc.scale());
        if (getMaxHealth() != npc.health()) {
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(npc.health());
            setHealth(getMaxHealth());
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot != EquipmentSlot.BODY) setItemSlot(slot, npc.equipment().getOrDefault(slot, ItemStack.EMPTY).copy());
        }
        clearRestriction();
        double damage = 3;
        double sight = 16;
        if (role() instanceof Role.Guard guard) {
            damage = guard.damage();
            sight = guard.range() + 4;
            // It doesn't let itself be lured away.
            if (home != null) restrictTo(home, guard.range() + 4);
        } else if (role() instanceof Role.Follower follower) {
            damage = follower.damage();
        }
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
        getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(sight);
        if (!(role() instanceof Role.Follower)) bossId = null;
        if (!fights()) setTarget(null);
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
        MobData.CODEC.encodeStart(NbtOps.INSTANCE, memory).ifSuccess(saved -> tag.put("Memory", saved));
        if (!disguise().isEmpty()) tag.put("LooksLike", disguise());
        if (!sold.isEmpty()) {
            CompoundTag counts = new CompoundTag();
            sold.forEach(counts::putInt);
            tag.put("Sold", counts);
            tag.putLong("RestockAt", restockAt);
        }
        if (!worker.bags().isEmpty()) tag.put("Bags", worker.save(registryAccess()));
        if (bossId != null) {
            tag.putUUID("Boss", bossId);
            tag.putLong("HiredUntil", hiredUntil);
            tag.putBoolean("Waiting", waiting);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        npcId = tag.getString("Npc");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        homeYaw = tag.getFloat("HomeYaw");
        memory = tag.contains("Memory") ? MobData.CODEC.parse(NbtOps.INSTANCE, tag.get("Memory")).result().orElseGet(() -> new MobData("")) : new MobData("");
        setDisguise(tag.getCompound("LooksLike"));
        sold.clear();
        CompoundTag counts = tag.getCompound("Sold");
        for (String key : counts.getAllKeys()) sold.put(key, counts.getInt(key));
        restockAt = tag.getLong("RestockAt");
        bossId = tag.hasUUID("Boss") ? tag.getUUID("Boss") : null;
        hiredUntil = tag.getLong("HiredUntil");
        waiting = tag.getBoolean("Waiting");
        worker.load(tag.getList("Bags", Tag.TAG_COMPOUND), registryAccess());
    }

    // ------------------------------------------------------------------ talking

    /** Comes before anything held in the hand, so a name tag or a lead can't be used on it. */
    @Override
    public InteractionResult interactAt(Player player, Vec3 point, InteractionHand hand) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer serverPlayer && isAlive()) {
            if (player.isSecondaryUseActive() && player.isCreative() && Editing.mayEdit(serverPlayer)) {
                Editing.open(serverPlayer, EntryKind.NPC, npcId);
            } else {
                Conversations.begin(serverPlayer, this);
                SkillRunner.fire(this, Trigger.INTERACT, player);
            }
        }
        return InteractionResult.CONSUME;
    }

    // ------------------------------------------------------------------ trading

    /** How many times this was bought since the last restock. */
    int sold(String trade) {
        if (!sold.isEmpty() && level().getGameTime() >= restockAt) sold.clear();
        return sold.getOrDefault(trade, 0);
    }

    void countSale(String trade, int restockTicks) {
        int before = sold(trade);
        if (sold.isEmpty()) restockAt = level().getGameTime() + restockTicks;
        sold.put(trade, before + 1);
    }

    // ------------------------------------------------------------------ being hired

    /** True while it follows a player who hired it. */
    public boolean isHired() { return bossId != null; }

    public boolean isHiredBy(Player player) { return player.getUUID().equals(bossId); }

    /** The player who hired it. Null if nobody did, or while that player isn't in this world. */
    @Nullable
    ServerPlayer boss() {
        return bossId != null && level().getPlayerByUUID(bossId) instanceof ServerPlayer player && player.isAlive() ? player : null;
    }

    boolean isWaiting() { return waiting; }

    void setWaiting(boolean waiting) { this.waiting = waiting; }

    void hire(ServerPlayer player, Role.Follower job) {
        if (isHired()) return; // someone else was faster
        ItemStack price = job.price();
        if (price != null && !player.hasInfiniteMaterials()) {
            Predicate<ItemStack> fits = CustomItems.like(price);
            if (player.getInventory().clearOrCountMatchingItems(fits, 0, player.inventoryMenu.getCraftSlots()) < price.getCount()) {
                player.displayClientMessage(Component.literal("You need " + price.getCount() + " ").append(price.getHoverName()), true);
                return;
            }
            player.getInventory().clearOrCountMatchingItems(fits, price.getCount(), player.inventoryMenu.getCraftSlots());
            player.containerMenu.broadcastChanges();
        }
        bossId = player.getUUID();
        hiredUntil = job.ticks() == 0 ? 0 : level().getGameTime() + job.ticks();
        waiting = false;
        player.displayClientMessage(Component.empty().append(getDisplayName()).append(" follows you now"), true);
    }

    /** It goes back to where it came from. */
    void dismiss() {
        ServerPlayer boss = boss();
        if (boss != null) boss.displayClientMessage(Component.empty().append(getDisplayName()).append(" goes home"), true);
        bossId = null;
        setTarget(null);
    }

    public void appearAt(Vec3 spot) {
        getNavigation().stop();
        moveTo(spot.x, spot.y, spot.z, getYRot(), getXRot());
    }

    /** It would lose its boss and never find its way back. */
    @Override
    public boolean canUsePortal(boolean allowPassengers) { return false; }

    // ------------------------------------------------------------------ fighting

    boolean fights() { return role() instanceof Role.Guard || role() instanceof Role.Follower follower && follower.fights(); }

    /** Whom a guard attacks on sight. */
    boolean guardsAgainst(LivingEntity other) {
        if (!(role() instanceof Role.Guard guard)) return false;
        if (Factions.isHostile(this, other)) return true;
        if (!guard.monsters() || !Mobs.isMonster(other) || Factions.of(other) != null) return false;
        if (other instanceof Mob mob && guard.ignores().stream().anyMatch(id -> Mobs.is(mob, id))) return false;
        // Hitting a creeper with a sword only gets the place it protects blown up.
        if (other instanceof Creeper && !JobGoals.hasBow(this)) return false;
        return !(other instanceof NeutralMob neutral) || neutral.isAngry();
    }

    /** 0 if it walks up to who it fights. */
    int keepDistance() {
        NpcDefinition npc = definition();
        return npc == null ? 0 : npc.keepDistance();
    }

    @Override
    public void performRangedAttack(LivingEntity target, float power) {
        ItemStack bow = getMainHandItem();
        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, new ItemStack(Items.ARROW), power, bow);
        double x = target.getX() - getX();
        double z = target.getZ() - getZ();
        double y = target.getY(0.3333) - arrow.getY() + Math.sqrt(x * x + z * z) * 0.2;
        arrow.shoot(x, y, z, 1.6f, 4);
        // Damage goes up with speed, so this makes "damage: 3" mean about 3.
        arrow.setBaseDamage(getAttributeBaseValue(Attributes.ATTACK_DAMAGE) / 1.6);
        playSound(SoundEvents.ARROW_SHOOT, 1, 1 / (getRandom().nextFloat() * 0.4f + 0.8f));
        level().addFreshEntity(arrow);
    }

    GoalSelector targetGoals() { return targetSelector; }

    // ------------------------------------------------------------------ behaviour

    /** How far from its place it may be when nothing is going on. */
    int wanderRange() {
        NpcDefinition npc = definition();
        return npc == null ? 0 : npc.wander();
    }

    @Override
    protected void registerGoals() {
        worker = new Worker(this);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new JobGoals.Sword(this));
        goalSelector.addGoal(1, new JobGoals.Bow(this));
        goalSelector.addGoal(1, new JobGoals.Caster(this));
        goalSelector.addGoal(2, new TalkGoal());
        goalSelector.addGoal(3, new JobGoals.FollowBoss(this));
        goalSelector.addGoal(3, new WorkGoal(this, worker));
        goalSelector.addGoal(4, new JobGoals.GoHome(this));
        JobGoals.addTo(this);
        goalSelector.addGoal(5, new RandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() { return wanderRange() > 0 && !isHired() && super.canUse(); }

            @Override
            @Nullable
            protected Vec3 getPosition() {
                Vec3 spot = LandRandomPos.getPos(NpcEntity.this, Math.min(10, wanderRange()), 4);
                return spot != null && home != null && home.closerToCenterThan(spot, wanderRange()) ? spot : null;
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8, 1) {
            @Override
            public boolean canUse() {
                NpcDefinition npc = definition();
                return npc != null && npc.lookAtPlayers() && super.canUse();
            }
        });
        goalSelector.addGoal(7, new FaceHomeGoal());
    }

    /** Stands still and looks at whoever it's talking to or trading with. */
    private class TalkGoal extends Goal {
        TalkGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Nullable
        private Player other() {
            ServerPlayer listener = Conversations.listenerOf(NpcEntity.this);
            return listener != null ? listener : Shop.customerOf(NpcEntity.this);
        }

        @Override
        public boolean canUse() { return other() != null; }

        @Override
        public void start() { getNavigation().stop(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Player player = other();
            if (player != null) getLookControl().setLookAt(player, 30, 30);
        }
    }

    /** One that stands still turns back to how it was placed. */
    private class FaceHomeGoal extends Goal {
        FaceHomeGoal() { setFlags(EnumSet.of(Flag.LOOK)); }

        @Override
        public boolean canUse() {
            return definition() != null && wanderRange() == 0 && !isHired();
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
        updateSwingTime();
        super.aiStep();
        if (level().isClientSide) return;
        if (!canBeHurt()) clearFire();
        if (isAlive()) SkillRunner.tick(this);
        if (isHired() && hiredUntil > 0 && level().getGameTime() >= hiredUntil) dismiss();
        if (definition() != null && roleOverride == null && !(role() instanceof Role.Worker)) worker.dropEverything(); // it got another job
    }

    /** What it carries isn't lost when it dies or someone takes it away. */
    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy()) worker.dropEverything();
        super.remove(reason);
    }

    /** Nobody wastes time on attacking one that can't be hurt. */
    @Override
    public boolean canBeSeenAsEnemy() { return canBeHurt() && super.canBeSeenAsEnemy(); }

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
