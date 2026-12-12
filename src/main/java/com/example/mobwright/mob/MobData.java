package com.example.mobwright.mob;

import com.example.mobwright.skill.Skill;
import com.mojang.serialization.Codec;

import java.util.HashMap;
import java.util.Map;

/**
 * The note stuck to every custom mob: which mob from the files it is.
 * Only the id is saved with the world. Cooldowns start over when the mob is loaded again.
 */
public final class MobData {
    public static final Codec<MobData> CODEC = Codec.STRING.xmap(MobData::new, MobData::id);

    private final String id;
    private final Map<Skill, Long> readyAt = new HashMap<>();

    public MobData(String id) {
        this.id = id;
    }

    public String id() { return id; }

    /** The game time at which this mob may use the skill again. */
    public long readyAt(Skill skill) { return readyAt.getOrDefault(skill, 0L); }

    public void setReadyAt(Skill skill, long gameTime) { readyAt.put(skill, gameTime); }

    /** After a reload the skills are new objects, so the old cooldowns mean nothing. */
    public void forgetCooldowns() { readyAt.clear(); }
}
