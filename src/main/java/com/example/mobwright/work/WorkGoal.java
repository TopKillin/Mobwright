package com.example.mobwright.work;

import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.PlayAnimationPayload;
import com.example.mobwright.npc.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** Walks to the next bit of work, does it, and looks for more. */
public final class WorkGoal extends Goal {
    private static final int LOOK_EVERY = 40;
    /** How often it looks for a way before it gives up on a place. */
    private static final int TRIES = 4;
    /** How many ticks it walks to one place. */
    private static final int PATIENCE = 800;

    private final NpcEntity npc;
    private final Worker worker;
    @Nullable private Work work;
    private int lookAgainAt;
    private int busyTicks;
    private int walkedTicks;
    private int tries;

    public WorkGoal(NpcEntity npc, Worker worker) {
        this.npc = npc;
        this.worker = worker;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean find() {
        work = worker.isWorkTime() ? worker.next() : null;
        worker.setBusyWith(work == null ? null : work.pos());
        busyTicks = 0;
        walkedTicks = 0;
        tries = 0;
        if (work == null) return false;
        worker.say(work.about());
        return true;
    }

    @Override
    public boolean canUse() {
        if (npc.tickCount < lookAgainAt || worker.job() == null) return false;
        // Not all in the same tick.
        lookAgainAt = npc.tickCount + LOOK_EVERY + npc.getRandom().nextInt(10);
        return find();
    }

    @Override
    public boolean canContinueToUse() { return work != null && worker.job() != null; }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    private boolean isClose() {
        Vec3 spot = Vec3.atCenterOf(work.pos());
        double x = spot.x - npc.getX();
        double z = spot.z - npc.getZ();
        return x * x + z * z <= work.reach() * work.reach() && Math.abs(spot.y - npc.getEyeY()) <= work.height();
    }

    @Override
    public void tick() {
        if (work == null) return;
        BlockPos pos = work.pos();
        if (!work.still().getAsBoolean()) {
            finish();
            find();
            return;
        }
        npc.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (busyTicks == 0 && !isClose()) {
            walk(pos);
            return;
        }
        npc.getNavigation().stop();
        int needed = Math.max(1, (int) (work.ticks() / worker.job().speed()));
        if (busyTicks == 0) showChest(true);
        if (busyTicks % 6 == 0) {
            npc.swing(InteractionHand.MAIN_HAND);
            PlayAnimationPayload.send(npc, "work");
            if (work.breaking()) {
                SoundType sound = npc.level().getBlockState(pos).getSoundType(npc.level(), pos, npc);
                npc.level().playSound(null, pos, sound.getHitSound(), npc.getSoundSource(), sound.getVolume() / 4, sound.getPitch() / 2);
            }
        }
        if (++busyTicks < needed) {
            showCracks(busyTicks * 10 / needed);
            return;
        }
        Runnable act = work.act();
        finish();
        act.run();
        find();
    }

    private void walk(BlockPos pos) {
        boolean first = walkedTicks++ == 0;
        if (first || npc.getNavigation().isDone() && walkedTicks % 10 == 0) {
            if (++tries > TRIES) {
                giveUp(pos);
                return;
            }
            // Right next to it is best, but as close as it gets will do.
            npc.getNavigation().moveTo(npc.getNavigation().createPath(pos, 1), 1);
        } else if (walkedTicks > PATIENCE) {
            giveUp(pos);
        }
    }

    private void giveUp(BlockPos pos) {
        // It could be in a pit it dug, or behind a wall it built.
        if (work.important()) npc.appearAt(spotFor(worker.level(), work, npc.getDimensions(npc.getPose())));
        if (work.important() && isClose()) {
            walkedTicks = 0;
            tries = 0;
            return;
        }
        worker.avoid(pos);
        find();
    }

    /** Somewhere close enough to do this work, also in the corners of the square that findRoom looks in. */
    static Vec3 spotFor(ServerLevel level, Work work, EntityDimensions size) {
        return Mobs.findRoom(level, Vec3.atBottomCenterOf(work.pos().above()), Math.min(2.5, work.reach() * 0.7), size);
    }

    /** Takes away the cracks and closes the chest. */
    private void finish() {
        showCracks(-1);
        if (busyTicks > 0) showChest(false);
    }

    private void showCracks(int stage) {
        if (work != null && work.breaking()) worker.level().destroyBlockProgress(npc.getId(), work.pos(), stage);
    }

    private void showChest(boolean open) {
        Storage.Chest chest = work == null || work.breaking() ? null : Storage.at(worker.level(), work.pos());
        if (chest != null) chest.showOpen(open);
    }

    @Override
    public void stop() {
        finish();
        work = null;
        worker.setBusyWith(null);
        npc.getNavigation().stop();
    }
}
