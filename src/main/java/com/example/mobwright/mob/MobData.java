package com.example.mobwright.mob;

import com.example.mobwright.skill.Skill;
import com.example.mobwright.skill.Trigger;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The note stuck to every custom mob: which mob from the files it is, its phase, and which one-time skills it used.
 * Cooldowns aren't saved with the world. They start over when the mob is loaded again.
 */
public final class MobData {
    public static final String FIRST_PHASE = "normal";

    private static final Codec<MobData> FULL = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(MobData::id),
            Codec.STRING.optionalFieldOf("phase", FIRST_PHASE).forGetter(MobData::phase),
            Codec.STRING.listOf().optionalFieldOf("used", List.of()).forGetter(data -> List.copyOf(data.used)),
            BlockPos.CODEC.optionalFieldOf("home").forGetter(data -> Optional.ofNullable(data.home)),
            Codec.INT.optionalFieldOf("level", 1).forGetter(MobData::level),
            Codec.INT.optionalFieldOf("players", 0).forGetter(MobData::extraPlayers)
    ).apply(instance, MobData::new));
    /** Older worlds only have the id. */
    public static final Codec<MobData> CODEC = Codec.withAlternative(FULL, Codec.STRING, MobData::new);

    private final String id;
    private String phase;
    /** Keys of the skills with "once: true" that already happened. */
    private final Set<String> used;
    private final Map<Skill, Long> readyAt = new HashMap<>();
    @Nullable private BlockPos home;
    /** How many ticks ago it last had a target, or -1 if it isn't fighting. Not saved. */
    private int calmTicks = -1;
    /** Until players have had a moment to notice it. Not saved. */
    private boolean justSpawned;

    /** Its level, 1 if its file doesn't use levels. */
    private int level;
    /** How many players more than one were near when it spawned. */
    private int extraPlayers;

    public MobData(String id) { this(id, FIRST_PHASE, List.of(), Optional.empty(), 1, 0); }

    private MobData(String id, String phase, List<String> used, Optional<BlockPos> home, int level, int extraPlayers) {
        this.id = id;
        this.level = Math.max(1, level);
        this.extraPlayers = Math.max(0, extraPlayers);
        this.phase = phase;
        this.used = new HashSet<>(used);
        this.home = home.orElse(null);
    }

    public String id() { return id; }

    public int level() { return level; }

    public int extraPlayers() { return extraPlayers; }

    void setLevel(int level, int extraPlayers) {
        this.level = Math.max(1, level);
        this.extraPlayers = Math.max(0, extraPlayers);
    }

    boolean isJustSpawned() { return justSpawned; }
    void setJustSpawned(boolean justSpawned) { this.justSpawned = justSpawned; }

    /** Any name the files use. Skills can wait for it, so a boss can fight differently when it's nearly dead. */
    public String phase() { return phase; }

    public void setPhase(String phase) { this.phase = phase; }

    /** Where it was first seen. */
    BlockPos home(Mob mob) {
        if (home == null) home = mob.blockPosition();
        return home;
    }

    /** Notices the start and end of a fight. Mobs often lose their target for a moment, so the end takes a second. */
    @Nullable
    public Trigger updateFight(boolean hasTarget) {
        if (hasTarget) {
            boolean started = calmTicks < 0;
            calmTicks = 0;
            return started ? Trigger.FIGHT : null;
        }
        if (calmTicks < 0 || ++calmTicks < 20) return null;
        calmTicks = -1;
        return Trigger.CALM;
    }

    public boolean hasUsed(Skill skill) { return used.contains(skill.key()); }

    public void setUsed(Skill skill) { used.add(skill.key()); }

    /** The game time at which this mob may use the skill again. */
    public long readyAt(Skill skill) { return readyAt.getOrDefault(skill, 0L); }

    public void setReadyAt(Skill skill, long gameTime) { readyAt.put(skill, gameTime); }

    /** After a reload the skills are new objects, so the old cooldowns mean nothing. */
    public void forgetCooldowns() { readyAt.clear(); }
}
