package com.example.mobwright.model;

import com.example.mobwright.ModAttachments;
import com.example.mobwright.mob.Mobs;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * Where the parts of a body are, for skills. The server doesn't play animations, so this is where the bone is when the mob stands still.
 * It does turn with the body.
 */
public final class Bones {
    /** For bodies without a model of their own: x to the right, y up, z forward, as a part of its width and height. */
    private static final Map<String, Vec3> USUAL = Map.of("head", new Vec3(0, 0.85, 0), "right_hand", new Vec3(0.6, 0.45, 0.4),
            "left_hand", new Vec3(-0.6, 0.45, 0.4), "body", new Vec3(0, 0.5, 0));

    /** The middle of the body if it has no such bone. */
    public static Vec3 position(LivingEntity mob, String bone) {
        ModelLook look = mob.hasData(ModAttachments.MODEL) ? mob.getData(ModAttachments.MODEL) : ModelLook.NONE;
        ModelInfo info = look.isNone() ? null : Mobs.models().info(look.model());
        Vec3 offset;
        if (info != null && info.bones().containsKey(bone)) {
            offset = info.bones().get(bone).scale(mob.getScale());
        } else {
            Vec3 part = USUAL.getOrDefault(bone, USUAL.get("body"));
            offset = new Vec3(part.x * mob.getBbWidth(), part.y * mob.getBbHeight(), part.z * mob.getBbWidth());
        }
        float yaw = mob.yBodyRot * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        return mob.position().add(-cos * offset.x - sin * offset.z, offset.y, -sin * offset.x + cos * offset.z);
    }

    private Bones() {}
}
