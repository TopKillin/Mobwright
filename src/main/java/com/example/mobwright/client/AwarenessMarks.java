package com.example.mobwright.client;

import com.example.mobwright.network.AwarenessPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/** The "?" and "!" over the heads of mobs with senses. */
final class AwarenessMarks {
    private static final int CALM = 0;
    private static final int SUSPICIOUS = 1;
    private static final int ALERT = 2;
    private static final int SEARCHING = 3;

    private record Mark(int state, int meter, long since) {}

    private static final Map<Integer, Mark> MARKS = new HashMap<>();

    static void receive(AwarenessPayload payload) {
        if (payload.state() == CALM && payload.meter() == 0) MARKS.remove(payload.entityId());
        else MARKS.put(payload.entityId(), new Mark(payload.state(), payload.meter(), System.currentTimeMillis()));
    }

    static void clear() { MARKS.clear(); }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || MARKS.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Camera camera = event.getCamera();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;
        MARKS.entrySet().removeIf(entry -> minecraft.level.getEntity(entry.getKey()) == null);
        for (Map.Entry<Integer, Mark> entry : MARKS.entrySet()) {
            Entity entity = minecraft.level.getEntity(entry.getKey());
            Mark mark = entry.getValue();
            // A mob that has spotted you only shows "!" for a few seconds.
            if (mark.state() == ALERT && System.currentTimeMillis() - mark.since() > 3000) continue;
            String text = mark.state() == ALERT ? "!" : "?";
            int color = switch (mark.state()) {
                case ALERT -> 0xFFFF3030;
                case SEARCHING -> 0xFFFF9020;
                default -> mark.meter() >= 7 ? 0xFFFF9020 : mark.meter() >= 3 ? 0xFFFFE040 : 0xFFFFFFFF;
            };
            boolean named = entity.hasCustomName() && entity.isCustomNameVisible();
            Vec3 at = entity.getPosition(partialTick).add(0, entity.getBbHeight() + (named ? 0.85 : 0.55), 0).subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(camera.rotation());
            float size = mark.state() == SUSPICIOUS ? 0.05f + 0.004f * mark.meter() : 0.08f;
            pose.scale(size, -size, size);
            font.drawInBatch(text, -font.width(text) / 2f, -font.lineHeight, color, false, pose.last().pose(), buffers,
                    Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private AwarenessMarks() {}
}
