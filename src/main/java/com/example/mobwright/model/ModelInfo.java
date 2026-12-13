package com.example.mobwright.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the server knows about a Blockbench model. It never draws one, but it can tell you when a name is wrong, and where a hand is.
 *
 * @param bones      the point each bone turns around, in blocks: x to its right, y up, z forward
 * @param animations their names, without Blockbench's "animation.my_mob." in front
 */
public record ModelInfo(Map<String, Vec3> bones, Set<String> animations) {
    /** Throws an exception if a file can't be read. */
    static ModelInfo read(Path geometry, @Nullable Path animation) throws IOException {
        try {
            Map<String, Vec3> bones = new LinkedHashMap<>();
            for (JsonElement each : json(geometry).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
                JsonObject bone = each.getAsJsonObject();
                JsonArray pivot = bone.getAsJsonArray("pivot");
                bones.put(bone.get("name").getAsString(), pivot == null ? Vec3.ZERO
                        : new Vec3(-pivot.get(0).getAsDouble() / 16, pivot.get(1).getAsDouble() / 16, -pivot.get(2).getAsDouble() / 16));
            }
            Set<String> animations = new LinkedHashSet<>();
            if (animation != null) {
                for (String name : json(animation).getAsJsonObject("animations").keySet()) animations.add(name.substring(name.lastIndexOf('.') + 1));
            }
            return new ModelInfo(bones, animations);
        } catch (JsonParseException | IllegalStateException | NullPointerException | IndexOutOfBoundsException | UnsupportedOperationException | ClassCastException e) {
            throw new IOException("This isn't a file from Blockbench", e);
        }
    }

    private static JsonObject json(Path file) throws IOException { return JsonParser.parseString(Files.readString(file)).getAsJsonObject(); }
}
