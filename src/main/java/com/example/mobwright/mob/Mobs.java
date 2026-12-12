package com.example.mobwright.mob;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.model.ModelFiles;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The loaded mobs, and everything needed to create and recognise them in the world. */
public final class Mobs {
    private static Map<String, MobDefinition> definitions = Map.of();
    private static MobLoader.Result lastLoad = new MobLoader.Result(Map.of(), List.of(), List.of());

    public static Map<String, MobDefinition> definitions() { return definitions; }

    public static MobLoader.Result lastLoad() { return lastLoad; }

    /** Reads the files again and updates the mobs that are already in the world. */
    public static MobLoader.Result reload(MinecraftServer server) {
        return reload(server, MobwrightMod.folder());
    }

    static MobLoader.Result reload(MinecraftServer server, Path folder) {
        lastLoad = MobLoader.load(folder.resolve("mobs"), server.registryAccess(),
                ModelFiles.scan(folder.resolve("models")), definitions);
        definitions = lastLoad.mobs();
        MobwrightMod.LOGGER.info("Loaded {} mobs", definitions.size());
        lastLoad.problems().forEach(problem -> MobwrightMod.LOGGER.warn("{}", problem));
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                MobData data = entity instanceof Mob mob ? dataOf(mob) : null;
                if (data == null) continue;
                data.forgetCooldowns();
                updateModel((Mob) entity);
            }
        }
        return lastLoad;
    }

    static void clear() {
        definitions = Map.of();
    }

    // ------------------------------------------------------------------ recognising

    /** Null if this is an ordinary mob. */
    @Nullable
    public static MobData dataOf(Mob mob) {
        return mob.hasData(ModAttachments.MOB) ? mob.getData(ModAttachments.MOB) : null;
    }

    /** Null if this is an ordinary mob, or one whose entry was deleted from the files. */
    @Nullable
    public static MobDefinition definitionOf(Mob mob) {
        MobData data = dataOf(mob);
        return data == null ? null : definitions.get(data.id());
    }

    /** Counts mobs by custom id, or by normal id ("zombie") if there's no custom mob with that name. */
    public static int countNearby(ServerLevel level, String id, Vec3 center, double blocks) {
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(center, blocks * 2, blocks * 2, blocks * 2), mob -> {
            MobData data = dataOf(mob);
            if (definitions.containsKey(id)) return data != null && data.id().equals(id);
            return data == null && EntityType.getKey(mob.getType()).equals(ResourceLocation.tryParse(id));
        }).size();
    }

    /** Tells players' games which model to show. They don't have the mob files, only the model files. */
    static void updateModel(Mob mob) {
        MobDefinition definition = definitionOf(mob);
        String model = definition == null || definition.model() == null ? "" : definition.model();
        String current = mob.hasData(ModAttachments.MODEL) ? mob.getData(ModAttachments.MODEL) : "";
        if (!Objects.equals(model, current)) mob.setData(ModAttachments.MODEL, model);
    }

    // ------------------------------------------------------------------ creating

    /** Spawns a custom mob, or an ordinary one if no custom mob has this id. Returns null if neither exists. */
    @Nullable
    public static Mob spawnAny(ServerLevel level, String id, Vec3 position, float yaw) {
        MobDefinition definition = definitions.get(id);
        if (definition != null) return spawn(level, definition, position, yaw);
        ResourceLocation key = ResourceLocation.tryParse(id);
        EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
        Mob mob = type == null ? null : create(level, type, position, yaw);
        if (mob != null) level.addFreshEntityWithPassengers(mob);
        return mob;
    }

    /** Returns null if the game refused to create it. */
    @Nullable
    public static Mob spawn(ServerLevel level, MobDefinition definition, Vec3 position, float yaw) {
        Mob mob = create(level, definition.base(), position, yaw);
        if (mob == null) return null;
        // Some mobs are born with a rider. Ours come exactly as described.
        mob.getPassengers().forEach(Entity::discard);
        mob.ejectPassengers();

        mob.setData(ModAttachments.MOB, new MobData(definition.id()));
        updateModel(mob);
        mob.setBaby(definition.baby());
        definition.attributes().forEach((attribute, value) -> setAttribute(mob, attribute, value));
        mob.setHealth(mob.getMaxHealth());
        if (definition.name() != null) {
            mob.setCustomName(definition.name());
            mob.setCustomNameVisible(definition.showName());
        }
        if (definition.equipment() != null) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot == EquipmentSlot.BODY) continue;
                mob.setItemSlot(slot, definition.equipment().getOrDefault(slot, ItemStack.EMPTY).copy());
                mob.setDropChance(slot, definition.equipmentDropChance());
            }
            mob.setCanPickUpLoot(false);
        }
        if (!definition.despawn()) mob.setPersistenceRequired();
        mob.setSilent(definition.silent());
        mob.setGlowingTag(definition.glowing());

        if (!level.addFreshEntity(mob)) return null;
        SkillRunner.fire(mob, Trigger.SPAWN, null);
        return mob;
    }

    @Nullable
    private static Mob create(ServerLevel level, EntityType<?> type, Vec3 position, float yaw) {
        Entity entity = type.create(level);
        if (!(entity instanceof Mob mob)) {
            if (entity != null) entity.discard();
            return null;
        }
        mob.moveTo(position.x, position.y, position.z, Mth.wrapDegrees(yaw), 0);
        mob.yHeadRot = mob.getYRot();
        mob.yBodyRot = mob.getYRot();
        // Without this, zombies are sometimes babies riding chickens.
        SpawnGroupData group = mob instanceof Zombie ? new Zombie.ZombieGroupData(false, false) : null;
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(position)), MobSpawnType.MOB_SUMMONED, group);
        return mob;
    }

    private static void setAttribute(Mob mob, Holder<Attribute> attribute, double value) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) return;
        // Drops the random bonuses the game gives some mobs, so "health: 80" means exactly 80.
        instance.removeModifiers();
        instance.setBaseValue(value);
    }

    /** A free spot near {@code around} that can be reached in a straight line, so nothing ends up inside a wall. */
    public static Vec3 findRoom(ServerLevel level, LivingEntity around, double radius) {
        RandomSource random = around.getRandom();
        for (int attempt = 0; attempt < 12; attempt++) {
            double x = around.getX() + (random.nextDouble() * 2 - 1) * radius;
            double z = around.getZ() + (random.nextDouble() * 2 - 1) * radius;
            for (int up = 0; up <= 2; up++) {
                Vec3 spot = new Vec3(x, around.getY() + up, z);
                boolean free = level.noCollision(new AABB(spot.x - 0.4, spot.y + 0.01, spot.z - 0.4, spot.x + 0.4, spot.y + 1.9, spot.z + 0.4));
                if (!free) continue;
                boolean reachable = level.clip(new ClipContext(around.getEyePosition(), spot.add(0, 1, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, around)).getType() == HitResult.Type.MISS;
                if (reachable) return spot;
            }
        }
        return around.position();
    }

    private Mobs() {}
}
