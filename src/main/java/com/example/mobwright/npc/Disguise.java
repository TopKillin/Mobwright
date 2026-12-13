package com.example.mobwright.npc;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.ModEntities;
import com.example.mobwright.editor.Editing;
import com.example.mobwright.network.EditorPayloads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Lets an NPC look like any mob in the game, also those from other mods.
 *
 * The server makes one of those mobs without putting it in the world, and writes down what it's like. Many mobs choose
 * their clothes and weapons at that moment. Players' games get that description, make the same mob from it, and draw it
 * where the NPC is.
 */
public final class Disguise {
    private static final String WIDTH = "MobwrightWidth";
    private static final String HEIGHT = "MobwrightHeight";
    private static final String EYES = "MobwrightEyes";

    /** What has nothing to do with how it looks. Some of it is big, and some is only for the server. */
    private static final List<String> NOT_LOOKS = List.of("UUID", "Pos", "Motion", "Rotation", "Passengers", "Brain", "Health",
            "attributes", "active_effects", "neoforge:attachments", "Offers", "CustomName");

    /** False for things that aren't a creature, like arrows and boats. */
    public static boolean isPossible(EntityType<?> type) {
        return DefaultAttributes.hasSupplier(type) && type != EntityType.PLAYER && type != ModEntities.NPC.get();
    }

    public static List<EntityType<?>> all() {
        return BuiltInRegistries.ENTITY_TYPE.stream().<EntityType<?>>map(type -> type).filter(Disguise::isPossible).toList();
    }

    /** The editor wants to show what a mob looks like. */
    public static void sendLook(ServerPlayer player, String mob) {
        EntityType<?> type = Editing.mayEdit(player) ? EntityType.byString(mob).orElse(null) : null;
        if (type == null || !isPossible(type)) return;
        PacketDistributor.sendToPlayer(player, new EditorPayloads.Look(mob, create(player.serverLevel(), type, player.position())));
    }

    /** Describes a new mob of this kind. Empty if it can't be made. */
    static CompoundTag create(ServerLevel level, EntityType<?> type, Vec3 position) {
        Entity entity = null;
        try {
            entity = type.create(level);
            if (!(entity instanceof LivingEntity living)) return new CompoundTag();
            living.moveTo(position);
            if (living instanceof Mob mob) {
                // Without this, zombies are sometimes babies riding chickens.
                SpawnGroupData group = mob instanceof Zombie ? new Zombie.ZombieGroupData(false, false) : null;
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(position)), MobSpawnType.COMMAND, group);
                mob.getPassengers().forEach(Entity::discard);
            }
            CompoundTag look = living.saveWithoutId(new CompoundTag());
            NOT_LOOKS.forEach(look::remove);
            look.putString("id", EntityType.getKey(type).toString());
            EntityDimensions size = living.getDimensions(Pose.STANDING);
            look.putFloat(WIDTH, size.width());
            look.putFloat(HEIGHT, size.height());
            look.putFloat(EYES, size.eyeHeight());
            return look;
        } catch (RuntimeException e) {
            // Another mod's mob may not be prepared for this.
            MobwrightMod.LOGGER.error("Can't make an NPC look like {}", EntityType.getKey(type), e);
            return new CompoundTag();
        } finally {
            if (entity != null) entity.discard();
        }
    }

    static boolean isOf(CompoundTag look, EntityType<?> type) { return look.getString("id").equals(EntityType.getKey(type).toString()); }

    static EntityDimensions sizeOf(CompoundTag look) {
        return EntityDimensions.scalable(look.getFloat(WIDTH), look.getFloat(HEIGHT)).withEyeHeight(look.getFloat(EYES));
    }

    private Disguise() {}
}
