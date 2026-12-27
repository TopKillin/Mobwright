package com.example.mobwright.stealth;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.MobwrightMod;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.mob.MobAi;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.AwarenessPayload;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stealth: mobs with {@code senses} have to see or hear a player before they attack them. What they see depends on where
 * they look, the light, sneaking and cover. A meter fills while they see someone; when it's full they spot them, tell
 * their friends, and fight. When they lose them, they search where they last saw them, and give up after a while.
 */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class Stealth {
    private static final int EVERY = 2;
    /** This close it notices you whichever way it looks, unless you sneak. */
    private static final double FEELS = 2.5;
    private static final double FAR = 64;

    /** How loud things are. 1 is heard at the mob's full hearing range. */
    private static final Map<Holder<GameEvent>, Double> LOUDNESS = new HashMap<>();

    static {
        LOUDNESS.put(GameEvent.STEP, 0.35);
        LOUDNESS.put(GameEvent.SWIM, 0.35);
        LOUDNESS.put(GameEvent.HIT_GROUND, 0.6);
        LOUDNESS.put(GameEvent.PROJECTILE_LAND, 0.8);
        LOUDNESS.put(GameEvent.PROJECTILE_SHOOT, 0.5);
        LOUDNESS.put(GameEvent.BLOCK_DESTROY, 1.0);
        LOUDNESS.put(GameEvent.BLOCK_PLACE, 0.6);
        LOUDNESS.put(GameEvent.BLOCK_OPEN, 0.5);
        LOUDNESS.put(GameEvent.BLOCK_CLOSE, 0.5);
        LOUDNESS.put(GameEvent.CONTAINER_OPEN, 0.5);
        LOUDNESS.put(GameEvent.CONTAINER_CLOSE, 0.5);
        LOUDNESS.put(GameEvent.ENTITY_DAMAGE, 1.0);
        LOUDNESS.put(GameEvent.EXPLODE, 3.0);
        LOUDNESS.put(GameEvent.PRIME_FUSE, 0.8);
        LOUDNESS.put(GameEvent.NOTE_BLOCK_PLAY, 1.5);
        LOUDNESS.put(GameEvent.INSTRUMENT_PLAY, 2.0);
    }

    /** Players who can't be seen or heard until this game time. */
    private static final Map<UUID, Long> HIDDEN = new HashMap<>();

    @Nullable
    public static Senses sensesOf(Entity entity) {
        MobDefinition definition = entity instanceof Mob mob ? Mobs.definitionOf(mob) : null;
        return definition == null ? null : definition.senses();
    }

    public static Awareness awarenessOf(Mob mob) { return mob.getData(ModAttachments.AWARENESS); }

    // ------------------------------------------------------------------ seeing

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || !mob.isAlive() || mob.tickCount % EVERY != 0) return;
        Senses senses = sensesOf(mob);
        if (senses != null) update(mob, senses);
    }

    private static void update(Mob mob, Senses senses) {
        Awareness awareness = awarenessOf(mob);
        ServerLevel level = (ServerLevel) mob.level();
        if (awareness.deadlyHit != null) {
            // It should have died, but something saved it, like a totem. So now it knows after all.
            Player attacker = level.getPlayerByUUID(awareness.deadlyHit);
            awareness.deadlyHit = null;
            if (attacker != null && !ignores(attacker)) spot(mob, senses, attacker, true);
        }
        boolean sawSpotted = false;
        Set<UUID> seen = new HashSet<>();
        for (Player player : level.players()) {
            double distance = player.distanceTo(mob);
            if (distance > Math.max(senses.sight(), FEELS) + 1) continue;
            double range = seeRange(mob, senses, player);
            if (range <= 0 || distance > range) continue;
            UUID id = player.getUUID();
            seen.add(id);
            if (awareness.state == Awareness.State.ALERT && id.equals(awareness.spotted)) {
                sawSpotted = true;
                awareness.lookAt = player.position();
                continue;
            }
            float gain = distance <= FEELS ? 1 : (float) (EVERY / Math.max(1.0, senses.notice()) * (1 + 2 * (1 - distance / range)));
            float now = Math.min(1, awareness.of(id) + gain);
            awareness.suspicion.put(id, now);
            if (awareness.state != Awareness.State.ALERT) {
                if (awareness.state == Awareness.State.CALM) awareness.state = Awareness.State.SUSPICIOUS;
                awareness.lookAt = player.position();
                awareness.timer = senses.search();
                mob.getLookControl().setLookAt(player);
                if (now >= 1) spot(mob, senses, player, true);
            }
        }
        // Forgets slowly what it doesn't see now.
        float loss = (float) (EVERY / Math.max(1.0, senses.notice() * 4.0));
        for (var entries = awareness.suspicion.entrySet().iterator(); entries.hasNext(); ) {
            Map.Entry<UUID, Float> entry = entries.next();
            if (seen.contains(entry.getKey()) || entry.getKey().equals(awareness.spotted)) continue;
            if (entry.getValue() - loss <= 0) entries.remove();
            else entry.setValue(entry.getValue() - loss);
        }

        switch (awareness.state) {
            case ALERT -> {
                Player target = awareness.spotted == null ? null : level.getPlayerByUUID(awareness.spotted);
                if (target == null || !target.isAlive() || ignores(target)) {
                    calmDown(mob, awareness);
                } else {
                    awareness.unseen = sawSpotted ? 0 : awareness.unseen + EVERY;
                    if (awareness.unseen > senses.losesSight()) search(mob, awareness, senses, awareness.lookAt != null ? awareness.lookAt : target.position());
                    else if (mob.getTarget() == null) mob.setTarget(target);
                }
            }
            case SUSPICIOUS, SEARCHING -> {
                // The time only runs once it's there, or can't get any closer.
                boolean there = awareness.lookAt == null || mob.position().distanceTo(awareness.lookAt) <= 3 || mob.getNavigation().isDone();
                if (there) awareness.timer -= EVERY;
                if (awareness.timer <= 0 && awareness.meter() < 0.05f) calmDown(mob, awareness);
            }
            case CALM -> {}
        }
        sync(mob, awareness);
    }

    /**
     * How far away it can see this player right now, or 0 if it can't. Only things in front of it count, except someone
     * right behind it who isn't sneaking, or who bumps into it. Darkness, sneaking, invisibility and standing in leaves or
     * tall grass make it shorter.
     */
    static double seeRange(Mob mob, Senses senses, Player player) {
        if (ignores(player) || !player.isAlive()) return 0;
        if (!looksTowards(mob, senses, player.getEyePosition())) {
            boolean near = player.isCrouching() ? mob.getBoundingBox().inflate(0.1).intersects(player.getBoundingBox())
                    : player.getEyePosition().distanceTo(mob.getEyePosition()) <= FEELS;
            return near && mob.getSensing().hasLineOfSight(player) ? FEELS : 0;
        }
        if (!mob.getSensing().hasLineOfSight(player)) return 0;
        double range = senses.sight();
        int light = mob.level().getMaxLocalRawBrightness(player.blockPosition());
        range *= 0.3 + 0.7 * light / 15.0;
        if (player.isCrouching()) range *= 0.6;
        range *= player.getVisibilityPercent(mob); // invisibility, and a mob head of its kind
        if (inCover(player)) range *= 0.5;
        return Math.max(range, FEELS);
    }

    /** Whether this place is in front of it. There may be a wall in between. */
    private static boolean looksTowards(Mob mob, Senses senses, Vec3 where) {
        if (senses.angle() >= 360) return true;
        Vec3 looking = Vec3.directionFromRotation(mob.getXRot(), mob.getYHeadRot());
        double cosine = looking.dot(where.subtract(mob.getEyePosition()).normalize());
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosine)))) <= senses.angle() / 2;
    }

    /** Standing in leaves, tall grass, flowers or vines. */
    private static boolean inCover(Player player) {
        for (BlockPos pos : List.of(player.blockPosition(), BlockPos.containing(player.getEyePosition()))) {
            BlockState state = player.level().getBlockState(pos);
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.REPLACEABLE_BY_TREES)) return true;
        }
        return false;
    }

    /** Creative, spectators and hidden players are left alone. */
    private static boolean ignores(Player player) {
        return player.isCreative() || player.isSpectator() || isHidden(player);
    }

    public static boolean isHidden(Player player) {
        Long until = HIDDEN.get(player.getUUID());
        return until != null && until > player.level().getGameTime();
    }

    // ------------------------------------------------------------------ spotting

    /** It has seen enough: it fights this player, and maybe tells its friends. */
    public static void spot(Mob mob, Senses senses, Player player, boolean alarm) {
        Awareness awareness = awarenessOf(mob);
        boolean already = awareness.state == Awareness.State.ALERT && player.getUUID().equals(awareness.spotted);
        awareness.state = Awareness.State.ALERT;
        awareness.spotted = player.getUUID();
        awareness.suspicion.put(player.getUUID(), 1f);
        awareness.unseen = 0;
        awareness.lookAt = player.position();
        mob.setTarget(player);
        sync(mob, awareness);
        if (already) return;
        SkillRunner.fire(mob, Trigger.ALERT, player);
        if (!alarm || senses.alarm() <= 0) return;
        for (Mob friend : mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(senses.alarm()),
                other -> other != mob && other.isAlive() && areFriends(mob, other))) {
            // It shouts, and walls muffle that.
            if (friend.distanceTo(mob) > senses.alarm() / 2 && !friend.hasLineOfSight(mob)) continue;
            Senses theirs = sensesOf(friend);
            if (theirs != null) spot(friend, theirs, player, false);
            else if (friend.getTarget() == null && friend.canAttack(player)) friend.setTarget(player);
        }
    }

    /** The same faction, the same pack, or the same kind of mob. */
    private static boolean areFriends(Mob mob, Mob other) {
        if (Factions.sameFaction(mob, other) || Minions.sameSide(mob, other)) return true;
        MobData one = Mobs.dataOf(mob);
        MobData two = Mobs.dataOf(other);
        return one != null && two != null && one.id().equals(two.id());
    }

    /** Lost them: it goes to look where it last saw them. */
    private static void search(Mob mob, Awareness awareness, Senses senses, Vec3 where) {
        if (awareness.spotted != null) awareness.suspicion.put(awareness.spotted, 0.6f); // it knows what to look for
        awareness.state = Awareness.State.SEARCHING;
        awareness.spotted = null;
        awareness.lookAt = where;
        awareness.timer = senses.search();
        if (mob.getTarget() instanceof Player) mob.setTarget(null);
        sync(mob, awareness);
    }

    private static void calmDown(Mob mob, Awareness awareness) {
        awareness.state = Awareness.State.CALM;
        awareness.spotted = null;
        awareness.lookAt = null;
        if (mob.getTarget() instanceof Player) mob.setTarget(null);
    }

    /** Only players it has spotted can become its target. */
    @SubscribeEvent
    static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getNewAboutToBeSetTarget() instanceof Player player)) return;
        if (sensesOf(mob) == null) return;
        Awareness awareness = awarenessOf(mob);
        boolean spotted = awareness.state == Awareness.State.ALERT && player.getUUID().equals(awareness.spotted);
        if (!spotted) event.setCanceled(true);
    }

    /** A hit from someone it hasn't spotted does extra damage. */
    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getSource().getEntity() instanceof Player player)) return;
        Senses senses = sensesOf(mob);
        if (senses == null) return;
        Awareness awareness = awarenessOf(mob);
        boolean spotted = awareness.state == Awareness.State.ALERT && player.getUUID().equals(awareness.spotted);
        double times = event.getSource().getDirectEntity() instanceof Projectile ? senses.sneakShot() : senses.sneakAttack();
        if (!spotted && times > 1) {
            event.setAmount(event.getAmount() * (float) times);
            ServerLevel level = (ServerLevel) mob.level();
            level.sendParticles(ParticleTypes.CRIT, mob.getX(), mob.getY(0.6), mob.getZ(), 20, 0.3, 0.4, 0.3, 0.3);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, player.getSoundSource(), 1, 0.7f);
        }
    }

    /**
     * Whoever survives a hit knows who did it, and tells its friends. One that dies before it spotted anyone can't, but
     * friends who see it fall come to look. First in line, so "when: hurt" skills already know it's spotted.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getSource().getEntity() instanceof Player player)) return;
        if (mob.level().isClientSide || player.isCreative() || player.isSpectator()) return;
        Senses senses = sensesOf(mob);
        if (senses == null) return;
        if (mob.getHealth() > 0) {
            spot(mob, senses, player, true);
        } else if (awarenessOf(mob).state != Awareness.State.ALERT) {
            awarenessOf(mob).deadlyHit = player.getUUID();
            showBody(mob);
        }
    }

    /** Friends who see this mob die come to look, without knowing who did it. */
    private static void showBody(Mob dead) {
        for (Mob friend : dead.level().getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(FAR),
                other -> other != dead && other.isAlive() && areFriends(dead, other))) {
            Senses senses = sensesOf(friend);
            if (senses == null || friend.distanceTo(dead) > senses.sight()) continue;
            if (awarenessOf(friend).state == Awareness.State.ALERT) continue;
            if (!looksTowards(friend, senses, dead.getEyePosition()) || !friend.hasLineOfSight(dead)) continue;
            comeLook(friend, senses, dead.position());
        }
    }

    /** It goes to have a look there. */
    private static void comeLook(Mob mob, Senses senses, Vec3 where) {
        Awareness awareness = awarenessOf(mob);
        if (awareness.state == Awareness.State.CALM) awareness.state = Awareness.State.SUSPICIOUS;
        awareness.lookAt = where;
        awareness.timer = senses.search();
        sync(mob, awareness);
    }

    // ------------------------------------------------------------------ hearing

    @SubscribeEvent
    static void onGameEvent(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Double loudness = LOUDNESS.get(event.getVanillaEvent());
        if (loudness == null) return;
        Entity source = event.getCause();
        // Mobs make noise all the time. Only what players do counts, and where their arrows and snowballs land.
        Player maker = source instanceof Player player ? player : null;
        boolean thrown = source instanceof Projectile projectile && projectile.getOwner() instanceof Player;
        if (maker == null && !thrown) return;
        if (maker != null && ignores(maker)) return;
        boolean step = event.getVanillaEvent().is(GameEvent.STEP.key());
        if (!event.getVanillaEvent().is(GameEvent.PROJECTILE_LAND.key())) {
            // Walking and landing on wool and carpets, and placing and breaking them. The same as for a warden. But a snowball
            // still lures a guard onto a carpet.
            BlockState floor = event.getContext().affectedState();
            if (floor != null && floor.is(BlockTags.DAMPENS_VIBRATIONS)) return;
        }
        // Landing there is still silent if it hurts. While that happens you're on the ground, but the fall isn't over yet.
        if (maker != null && event.getVanillaEvent().is(GameEvent.ENTITY_DAMAGE.key()) && maker.onGround() && maker.fallDistance > 0
                && maker.getBlockStateOn().is(BlockTags.DAMPENS_VIBRATIONS)) return;
        if (maker != null && step && maker.isSprinting()) loudness *= 2;
        noise(level, event.getEventPosition(), loudness, maker);
    }

    /**
     * Something made a noise here. Mobs that hear it come to have a look.
     *
     * @param maker the player who made it, who then becomes a bit suspicious. Null for a noise that only distracts
     */
    public static void noise(ServerLevel level, Vec3 where, double loudness, @Nullable Player maker) {
        double reach = Math.min(FAR, 128 * loudness);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, AABB.ofSize(where, reach * 2, reach * 2, reach * 2), Mob::isAlive)) {
            Senses senses = sensesOf(mob);
            if (senses == null) continue;
            double heard = senses.hearing() * loudness;
            double distance = mob.position().distanceTo(where);
            if (distance > heard) continue;
            Awareness awareness = awarenessOf(mob);
            if (awareness.state == Awareness.State.ALERT) {
                if (maker != null && maker.getUUID().equals(awareness.spotted)) awareness.lookAt = where;
                continue;
            }
            if (maker != null) {
                float now = Math.min(1, awareness.of(maker.getUUID()) + (float) (0.35 * (1 - distance / heard)));
                awareness.suspicion.put(maker.getUUID(), now);
                if (now >= 1) {
                    spot(mob, senses, maker, true);
                    continue;
                }
            }
            comeLook(mob, senses, where);
        }
    }

    // ------------------------------------------------------------------ for skills

    /** Mobs can't see or hear this player for a while, and those who fought them have to search. */
    public static void hide(Player player, int ticks) {
        HIDDEN.put(player.getUUID(), player.level().getGameTime() + ticks);
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FAR), Mob::isAlive)) {
            Senses senses = sensesOf(mob);
            if (senses == null) continue;
            Awareness awareness = awarenessOf(mob);
            awareness.suspicion.remove(player.getUUID());
            if (player.getUUID().equals(awareness.spotted)) {
                search(mob, awareness, senses, player.position());
                awareness.suspicion.remove(player.getUUID());
            }
        }
    }

    /** For a mob: it has spotted someone. For a player: a mob nearby has spotted them. */
    public static boolean isSpotted(Entity who) {
        if (who instanceof Mob mob && sensesOf(mob) != null) return awarenessOf(mob).state == Awareness.State.ALERT;
        if (!(who instanceof Player player)) return false;
        return !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FAR), mob -> sensesOf(mob) != null
                && awarenessOf(mob).state == Awareness.State.ALERT && player.getUUID().equals(awarenessOf(mob).spotted)).isEmpty();
    }

    // ------------------------------------------------------------------ showing it

    /** Tells players nearby when the "?" or "!" over its head changes. */
    private static void sync(Mob mob, Awareness awareness) {
        int meter = Math.round(awareness.meter() * 10);
        if (awareness.state == awareness.shownState && meter == awareness.shownMeter) return;
        awareness.shownState = awareness.state;
        awareness.shownMeter = meter;
        PacketDistributor.sendToPlayersTrackingEntity(mob, new AwarenessPayload(mob.getId(), awareness.state.ordinal(), meter));
    }

    // ------------------------------------------------------------------ searching

    /** Mobs lose their goals when they're unloaded, so they get this one every time they're loaded. */
    public static void addGoals(Mob mob) {
        for (WrappedGoal goal : List.copyOf(mob.goalSelector.getAvailableGoals())) {
            if (goal.getGoal() instanceof Investigate) mob.goalSelector.removeGoal(goal.getGoal());
        }
        if (sensesOf(mob) != null) mob.goalSelector.addGoal(MobAi.extraPriority(mob, 1), new Investigate(mob));
    }

    /** Walks to a noise or to where it last saw someone, and looks around there. */
    private static final class Investigate extends Goal implements MobAi.Extra {
        private final Mob mob;
        private int wait;
        private int lookAround;
        @Nullable private Vec3 lookingAt;

        Investigate(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean wanted() {
            if (sensesOf(mob) == null || mob.getTarget() != null) return false;
            Awareness awareness = awarenessOf(mob);
            return (awareness.state == Awareness.State.SUSPICIOUS || awareness.state == Awareness.State.SEARCHING) && awareness.lookAt != null;
        }

        @Override
        public boolean canUse() { return wanted(); }

        @Override
        public boolean canContinueToUse() { return wanted(); }

        @Override
        public void start() {
            wait = 0;
            lookAround = 0;
        }

        /** The game runs this only every other tick, so the counters count for themselves. */
        @Override
        public void tick() {
            Awareness awareness = awarenessOf(mob);
            Vec3 to = awareness.lookAt;
            if (to == null) return;
            if (mob.position().distanceTo(to) > 2) {
                if (--wait <= 0) {
                    mob.getNavigation().moveTo(to.x, to.y, to.z, awareness.state == Awareness.State.SEARCHING ? 1.1 : 0.9);
                    wait = 10;
                }
                mob.getLookControl().setLookAt(to.x, to.y + 1, to.z);
                return;
            }
            mob.getNavigation().stop();
            if (--lookAround <= 0 || lookingAt == null) {
                double angle = mob.getRandom().nextDouble() * Math.PI * 2;
                lookingAt = mob.getEyePosition().add(Math.cos(angle) * 6, 0, Math.sin(angle) * 6);
                lookAround = 10 + mob.getRandom().nextInt(10);
            }
            mob.getLookControl().setLookAt(lookingAt.x, lookingAt.y, lookingAt.z);
        }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { HIDDEN.clear(); }

    private Stealth() {}
}
