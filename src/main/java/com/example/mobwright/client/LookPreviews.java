package com.example.mobwright.client;

import com.example.mobwright.network.EditorPayloads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/** What every mob looks like, for the NPC editor. Only the server can tell, so this asks it and remembers the answer. */
final class LookPreviews {
    private static final CompoundTag NONE = new CompoundTag();
    private static final Map<String, CompoundTag> KNOWN = new HashMap<>();

    /** Empty while the answer isn't here yet, or if there's no such mob. */
    static CompoundTag of(String mob) {
        EntityType<?> type = mob.isBlank() ? null : EntityType.byString(mob).orElse(null);
        if (type == null) return NONE;
        String id = EntityType.getKey(type).toString();
        CompoundTag known = KNOWN.get(id);
        if (known != null) return known;
        KNOWN.put(id, NONE); // so it only asks once
        PacketDistributor.sendToServer(new EditorPayloads.AskLook(id));
        return NONE;
    }

    static void receive(EditorPayloads.Look look) { KNOWN.put(look.mob(), look.look()); }

    static void clear() { KNOWN.clear(); }

    private LookPreviews() {}
}
