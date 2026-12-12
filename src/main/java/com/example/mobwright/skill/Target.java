package com.example.mobwright.skill;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * What a skill affects: a mob or player, or just a place in the world.
 *
 * @param entity null if it's a place
 * @param place  null if it's a mob or player, because those move
 */
public record Target(@Nullable LivingEntity entity, @Nullable Vec3 place) {
    public static Target of(LivingEntity entity) { return new Target(entity, null); }

    public static Target at(Vec3 place) { return new Target(null, place); }

    /** Its feet, or the place. */
    public Vec3 position() { return entity == null ? place : entity.position(); }

    /** The middle of its body, or the place. */
    public Vec3 middle() { return entity == null ? place : entity.position().add(0, entity.getBbHeight() / 2, 0); }
}
