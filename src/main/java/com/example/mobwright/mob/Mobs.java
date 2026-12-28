package com.example.mobwright.mob;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModAttachments;
import com.example.mobwright.config.Range;
import com.example.mobwright.drop.DropTable;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.model.ModelFiles;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.model.SharedFiles;
import com.example.mobwright.npc.NpcDefinition;
import com.example.mobwright.npc.NpcEntity;
import com.example.mobwright.patrol.Patrol;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.skill.Trigger;
import com.example.mobwright.spawner.SpawnerDefinition;
import com.example.mobwright.spawning.SpawnRule;
import com.example.mobwright.stealth.Stealth;
import com.example.mobwright.work.Buildings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The loaded mobs, spawners and NPCs, and everything needed to create and recognise them in the world. */
public final class Mobs {
    private static MobLoader.Result lastLoad = MobLoader.Result.EMPTY;
    private static Path folder = MobwrightMod.folder();

    public static Map<String, MobDefinition> definitions() { return lastLoad.mobs(); }

    public static Map<String, SpawnerDefinition> spawners() { return lastLoad.spawners(); }

    public static Map<String, NpcDefinition> npcs() { return lastLoad.npcs(); }

    public static Map<String, Faction> factions() { return lastLoad.factions(); }

    /** The skills any mob can use. */
    public static Map<String, Skill.Shared> skills() { return lastLoad.skills(); }

    /** The shared drop tables. */
    public static Map<String, DropTable> drops() { return lastLoad.drops(); }

    public static Map<String, SpawnRule> spawnRules() { return lastLoad.spawnRules(); }

    /** Where the files in use came from. This is config/mobwright, except in tests. */
    public static Path folder() { return folder; }

    public static MobLoader.Result lastLoad() { return lastLoad; }

    /** Reads the files again and updates the mobs that are already in the world. */
    public static MobLoader.Result reload(MinecraftServer server) {
        return reload(server, folder);
    }

    /** Reads the files from another folder, for tests (also other mods' tests). */
    public static MobLoader.Result reload(MinecraftServer server, Path from) {
        folder = from;
        Buildings.forget();
        lastLoad = MobLoader.load(folder, server.registryAccess(), lastLoad);
        BossBars.clear();
        SharedFiles.update(server, folder, lastLoad.models());
        MobwrightMod.LOGGER.info("Loaded {} mobs, {} spawners and {} NPCs", lastLoad.mobs().size(),
                lastLoad.spawners().size(), lastLoad.npcs().size());
        lastLoad.problems().forEach(problem -> MobwrightMod.LOGGER.warn("{}", problem));
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof NpcEntity npc) {
                    npc.memory().forgetCooldowns();
                    npc.refresh();
                }
                MobData data = entity instanceof Mob mob ? dataOf(mob) : null;
                if (data == null) continue;
                data.forgetCooldowns();
                prepare((Mob) entity);
            }
        }
        return lastLoad;
    }

    /** The files in config/mobwright/models. */
    public static ModelFiles models() { return lastLoad.models(); }

    static void clear() {
        lastLoad = MobLoader.Result.EMPTY;
        BossBars.clear();
    }

    // ------------------------------------------------------------------ recognising

    /** Null if this is an ordinary mob. */
    @Nullable
    public static MobData dataOf(LivingEntity mob) {
        return mob.hasData(ModAttachments.MOB) ? mob.getData(ModAttachments.MOB) : null;
    }

    /** Null if this is an ordinary mob, or one whose entry was deleted from the files. */
    @Nullable
    public static MobDefinition definitionOf(Mob mob) {
        MobData data = dataOf(mob);
        return data == null ? null : definitions().get(data.id());
    }

    /** What a custom mob or an NPC remembers about its skills. Null for anyone else. */
    @Nullable
    public static MobData memoryOf(LivingEntity user) { return user instanceof NpcEntity npc ? npc.memory() : dataOf(user); }

    /** The skills of a custom mob or an NPC. */
    public static List<Skill> skillsOf(Mob mob) {
        if (mob instanceof NpcEntity npc) return npc.definition() == null ? List.of() : npc.definition().skills();
        MobDefinition definition = definitionOf(mob);
        return definition == null ? List.of() : definition.skills();
    }

    /** Counts mobs by custom id, or by normal id ("zombie") if there's no custom mob with that name. */
    public static int countNearby(ServerLevel level, String id, Vec3 center, double blocks) {
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(center, blocks * 2, blocks * 2, blocks * 2), mob -> is(mob, id)).size();
    }

    /** True if this mob has this custom id, or this normal id ("zombie") if there's no custom mob with that name. */
    public static boolean is(Mob mob, String id) {
        MobData data = dataOf(mob);
        if (definitions().containsKey(id)) return data != null && data.id().equals(id);
        return data == null && EntityType.getKey(mob.getType()).equals(ResourceLocation.tryParse(id));
    }

    /**
     * True for zombies and the like. Other mods don't always mark theirs the way Minecraft does, but then they put them
     * in a group of mobs that isn't friendly.
     */
    public static boolean isMonster(LivingEntity mob) {
        return mob instanceof Enemy || mob instanceof Mob && !mob.getType().getCategory().isFriendly();
    }

    /** Gives a mob that was just created or loaded what its file says but the game doesn't save. */
    static void prepare(Mob mob) {
        updateModel(mob);
        MobData data = dataOf(mob);
        if (data != null) data.home(mob);
        MobDefinition definition = definitionOf(mob);
        if (definition != null) definition.ai().apply(mob);
        Packs.addGoals(mob);
        Stealth.addGoals(mob);
        Patrol.addGoals(mob);
    }

    /** Tells players' games which model to show. They don't have the mob files, only the model files. */
    static void updateModel(Mob mob) {
        MobDefinition definition = definitionOf(mob);
        ModelLook model = definition == null ? ModelLook.NONE : definition.model();
        ModelLook current = mob.hasData(ModAttachments.MODEL) ? mob.getData(ModAttachments.MODEL) : ModelLook.NONE;
        if (!Objects.equals(model, current)) mob.setData(ModAttachments.MODEL, model);
    }

    // ------------------------------------------------------------------ creating

    /** Spawns a custom mob, or an ordinary one if no custom mob has this id. Returns null if neither exists. */
    @Nullable
    public static Mob spawnAny(ServerLevel level, String id, Vec3 position, float yaw) { return spawnAny(level, id, position, yaw, null); }

    /**
     * The same, with the level a spawner or spawn rule wants.
     *
     * @param forcedLevel null to let the mob's file decide
     */
    @Nullable
    public static Mob spawnAny(ServerLevel level, String id, Vec3 position, float yaw, @Nullable Range forcedLevel) {
        return spawnAny(level, id, position, yaw, forcedLevel, 0);
    }

    /** @param depth how many mobs deep this is in mounts and followers */
    @Nullable
    static Mob spawnAny(ServerLevel level, String id, Vec3 position, float yaw, @Nullable Range forcedLevel, int depth) {
        MobDefinition definition = definitions().get(id);
        if (definition != null) return spawn(level, definition, position, yaw, forcedLevel, depth);
        EntityType<?> type = baseOf(id);
        Mob mob = type == null ? null : create(level, type, position, yaw);
        if (mob != null) level.addFreshEntityWithPassengers(mob);
        return mob;
    }

    /** The normal mob behind a custom or normal id, or null if there's no such mob. */
    @Nullable
    public static EntityType<?> baseOf(String id) {
        MobDefinition definition = definitions().get(id);
        if (definition != null) return definition.base();
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
    }

    /** How much space a mob takes up, by custom or normal id. */
    public static EntityDimensions sizeOf(String id) {
        MobDefinition definition = definitions().get(id);
        EntityType<?> type = baseOf(id);
        if (type == null) return EntityType.ZOMBIE.getDimensions();
        double scale = definition == null ? 1 : definition.attributes().getOrDefault(Attributes.SCALE, 1.0);
        return type.getDimensions().scale((float) scale);
    }

    /** Returns null if the game refused to create it. */
    @Nullable
    public static Mob spawn(ServerLevel level, MobDefinition definition, Vec3 position, float yaw) {
        return spawn(level, definition, position, yaw, null, 0);
    }

    @Nullable
    private static Mob spawn(ServerLevel level, MobDefinition definition, Vec3 position, float yaw, @Nullable Range forcedLevel, int depth) {
        Mob mob = create(level, definition.base(), position, yaw);
        if (mob == null) return null;
        // Some mobs are born with a rider. Ours come exactly as described.
        mob.getPassengers().forEach(Entity::discard);
        mob.ejectPassengers();

        MobData data = new MobData(definition.id());
        data.setJustSpawned(true);
        BlockPos at = BlockPos.containing(position);
        data.setLevel(definition.levels().roll(level, at, forcedLevel), definition.levels().extraPlayers(level, at));
        mob.setData(ModAttachments.MOB, data);
        updateModel(mob);
        setStats(mob, definition);
        mob.setHealth(mob.getMaxHealth());
        if (!level.addFreshEntity(mob)) return null;
        definition.packs().spawnFor(level, mob, forcedLevel, depth);
        SkillRunner.fire(mob, Trigger.SPAWN, null);
        return mob;
    }

    /** Everything a mob gets only once, when it's made. Later the game may change it, for example when it's hurt or loses a sword. */
    private static void setStats(Mob mob, MobDefinition definition) {
        mob.setBaby(definition.baby());
        MobData data = dataOf(mob);
        int level = data == null ? 1 : data.level();
        int players = data == null ? 0 : data.extraPlayers();
        MobLevels levels = definition.levels();
        definition.attributes().forEach((attribute, value) -> setAttribute(mob, attribute, levels.stat(attribute, value, level, players)));
        for (Holder<Attribute> attribute : levels.stats()) {
            if (definition.attributes().containsKey(attribute) || mob.getAttribute(attribute) == null) continue;
            setAttribute(mob, attribute, levels.stat(attribute, MobDefinition.normalValue(mob.getType(), attribute), level, players));
        }
        if (definition.name() != null) {
            Component name = levels.nameFor(level);
            mob.setCustomName(name != null ? name : definition.name());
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
    }

    /**
     * Someone changed a mob in the editor: the ones that are already in the world get the new health, name, gear and so on.
     * Only their base can't change.
     *
     * @param before what it was like
     */
    public static void updateStats(MinecraftServer server, String id, @Nullable MobDefinition before) {
        MobDefinition now = definitions().get(id);
        if (now == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || !is(mob, id)) continue;
                float health = mob.getHealth() / mob.getMaxHealth();
                if (before != null) {
                    java.util.Set<Holder<Attribute>> changed = new java.util.LinkedHashSet<>(before.attributes().keySet());
                    changed.addAll(before.levels().stats());
                    for (Holder<Attribute> attribute : changed) {
                        // No longer in the file, so it gets the normal value again.
                        boolean stillSet = now.attributes().containsKey(attribute) || now.levels().stats().contains(attribute);
                        AttributeInstance instance = stillSet ? null : mob.getAttribute(attribute);
                        if (instance != null) instance.setBaseValue(MobDefinition.normalValue(mob.getType(), attribute));
                    }
                    if (before.name() != null && now.name() == null) mob.setCustomName(null);
                }
                setStats(mob, now);
                mob.setHealth(health * mob.getMaxHealth());
            }
        }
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

    /**
     * A free spot near {@code center} that can be reached in a straight line, so nothing ends up inside a wall
     * or in the next room. Uses {@code center} itself if it can't find one.
     */
    public static Vec3 findRoom(ServerLevel level, Vec3 center, double radius, EntityDimensions size) {
        Vec3 from = center.add(0, 1, 0);
        for (int attempt = 0; attempt < 12; attempt++) {
            double x = center.x + (level.random.nextDouble() * 2 - 1) * radius;
            double z = center.z + (level.random.nextDouble() * 2 - 1) * radius;
            for (int up : new int[]{0, 1, 2, -1, -2}) {
                Vec3 spot = new Vec3(x, center.y + up, z);
                boolean free = level.noCollision(size.makeBoundingBox(spot).deflate(0.01));
                boolean onGround = !level.noCollision(new AABB(x - 0.2, spot.y - 1, z - 0.2, x + 0.2, spot.y - 0.01, z + 0.2));
                if (!free || !onGround) continue;
                boolean reachable = level.clip(new ClipContext(from, spot.add(0, size.height() / 2, 0), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
                if (reachable) return spot;
            }
        }
        return center;
    }

    private Mobs() {}
}
