package com.example.mobwright.spawning;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.spawner.SpawnerDefinition;
import com.example.mobwright.spawner.SpawnerTicker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Makes the spawn rules work: brings new mobs into the world, and turns some normal mobs into custom ones. */
@EventBusSubscriber(modid = MobwrightMod.MODID)
public final class NaturalSpawns {
    /** How far away mobs still count for "max-nearby". */
    public static final int NEARBY = 64;
    /** The same as for normal mobs: you never see one appear right next to you. */
    private static final int CLOSEST = 24;
    private static final int FARTHEST = 56;
    private static final int ATTEMPTS = 12;

    /** Normal mobs that just came into the world and may have to be replaced. */
    private static final List<Mob> WAITING = new ArrayList<>();

    // ------------------------------------------------------------------ new mobs

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!WAITING.isEmpty()) {
            List<Mob> now = List.copyOf(WAITING);
            WAITING.clear();
            now.forEach(NaturalSpawns::replace);
        }
        for (SpawnRule rule : Mobs.spawnRules().values()) {
            // The second part keeps the rules from all having their turn in the same tick.
            if (rule.isReplacing() || (server.getTickCount() + Math.floorMod(rule.id().hashCode(), rule.every())) % rule.every() != 0) continue;
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
                if (player.getRandom().nextDouble() < rule.chance()) trySpawn(player, rule);
            }
        }
    }

    /** Looks for a fitting spot around a player. Returns how many mobs appeared. */
    static int trySpawn(ServerPlayer player, SpawnRule rule) {
        ServerLevel level = player.serverLevel();
        if (player.isSpectator() || !player.isAlive() || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return 0;
        String mob = SpawnerDefinition.pick(rule.mobs(), level.random);
        if (SpawnerTicker.wouldVanish(level, mob)) return 0;
        EntityType<?> base = Mobs.baseOf(mob);
        boolean hostile = base != null && base.getCategory() == MobCategory.MONSTER;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            BlockPos pos = randomSpot(level, player.blockPosition(), rule.where());
            if (pos == null || level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, CLOSEST)) continue;
            if (rule.whyNot(level, pos, mob) != null || !fits(level, pos, Mobs.sizeOf(mob), rule.where() == SpawnConditions.Place.WATER)) continue;
            if (hostile && SpawnGuards.holdsBack(level, pos)) continue;
            return spawnGroup(level, rule, mob, Vec3.atBottomCenterOf(pos));
        }
        return 0;
    }

    private static int spawnGroup(ServerLevel level, SpawnRule rule, String first, Vec3 center) {
        int nearby = rule.mobs().stream().map(SpawnerDefinition.Choice::mob).distinct().mapToInt(id -> Mobs.countNearby(level, id, center, NEARBY)).sum();
        int amount = Math.min(rule.group().roll(level.random), rule.maxNearby() - nearby);
        List<String> mobs = new ArrayList<>();
        List<Vec3> spots = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            String mob = i == 0 ? first : SpawnerDefinition.pick(rule.mobs(), level.random);
            if (SpawnerTicker.wouldVanish(level, mob)) continue;
            mobs.add(mob);
            spots.add(i == 0 || rule.where() == SpawnConditions.Place.WATER ? center : Mobs.findRoom(level, center, 4, Mobs.sizeOf(mob)));
        }
        int[] spawned = new int[1];
        rule.effects().spawn(level, spots, () -> {
            for (int i = 0; i < mobs.size(); i++) {
                if (Mobs.spawnAny(level, mobs.get(i), spots.get(i), level.random.nextFloat() * 360, rule.level()) != null) spawned[0]++;
            }
        });
        // With a warning they come later. Then the number counts as what's on its way.
        return rule.effects().warning() > 0 ? mobs.size() : spawned[0];
    }

    @Nullable
    private static BlockPos randomSpot(ServerLevel level, BlockPos around, SpawnConditions.Place where) {
        RandomSource random = level.random;
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = CLOSEST + random.nextDouble() * (FARTHEST - CLOSEST);
        int x = around.getX() + (int) Math.round(Math.cos(angle) * distance);
        int z = around.getZ() + (int) Math.round(Math.sin(angle) * distance);
        if (!level.isPositionEntityTicking(new BlockPos(x, around.getY(), z))) return null;

        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        boolean onTop = switch (where) {
            case SURFACE -> true;
            case UNDERGROUND -> false;
            // The Nether has a ceiling, and on top of that there's nothing.
            case ANYWHERE -> !level.dimensionType().hasCeiling() && random.nextBoolean();
            case WATER -> false;
        };
        if (onTop) return new BlockPos(x, top, z);
        if (where == SpawnConditions.Place.WATER) {
            int bottom = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            return surface <= bottom ? null : new BlockPos(x, bottom + random.nextInt(surface - bottom), z);
        }
        // Somewhere at about the same height as the player, and then down to the floor.
        int y = Math.min(top - 1, around.getY() + random.nextInt(41) - 20);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        for (int i = 0; i < 16 && pos.getY() > level.getMinBuildHeight(); i++, pos.move(Direction.DOWN)) {
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && hasFloor(level, pos)) return pos.immutable();
        }
        return null;
    }

    private static boolean hasFloor(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    private static boolean fits(ServerLevel level, BlockPos pos, EntityDimensions size, boolean swimming) {
        if (swimming ? !level.getFluidState(pos).is(FluidTags.WATER) : !level.getFluidState(pos).isEmpty() || !hasFloor(level, pos)) return false;
        return level.noCollision(size.makeBoundingBox(Vec3.atBottomCenterOf(pos)).deflate(0.01));
    }

    // ------------------------------------------------------------------ replacing normal mobs

    /**
     * Only marks mobs that the world made by itself. New land is made on other threads, where we can't do much more.
     */
    @SubscribeEvent
    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL && event.getSpawnType() != MobSpawnType.CHUNK_GENERATION) return;
        for (SpawnRule rule : Mobs.spawnRules().values()) {
            if (!rule.replaces().contains(event.getEntity().getType())) continue;
            event.getEntity().setData(ModAttachments.NATURAL, true);
            return;
        }
    }

    /** Not replaced right here: the land around it may not be ready yet, and then looking at it would freeze the game. */
    @SubscribeEvent
    static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof Mob mob && mob.hasData(ModAttachments.NATURAL)) WAITING.add(mob);
    }

    private static void replace(Mob mob) {
        if (mob.isRemoved() || !mob.isAlive()) return;
        ServerLevel level = (ServerLevel) mob.level();
        if (level.getChunkSource().getChunkNow(mob.chunkPosition().x, mob.chunkPosition().z) == null) {
            WAITING.add(mob);
            return;
        }
        mob.removeData(ModAttachments.NATURAL);
        if (mob.isPassenger() || mob.isVehicle()) return; // a spider with a skeleton on it stays as it is
        for (SpawnRule rule : Mobs.spawnRules().values()) {
            if (!rule.replaces().contains(mob.getType()) || level.random.nextDouble() >= rule.chance()) continue;
            String instead = SpawnerDefinition.pick(rule.mobs(), level.random);
            if (SpawnerTicker.wouldVanish(level, instead) || rule.whyNot(level, mob.blockPosition(), instead) != null) continue;
            if (Mobs.spawnAny(level, instead, mob.position(), mob.getYRot(), rule.level()) != null) mob.discard();
            return;
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) { WAITING.clear(); }

    private NaturalSpawns() {}
}
