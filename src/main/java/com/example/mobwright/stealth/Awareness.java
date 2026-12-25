package com.example.mobwright.stealth;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What a mob with senses knows about the players around it. Not saved: a loaded mob starts calm. */
public final class Awareness {
    public enum State {
        /** Doing what it always does. */
        CALM,
        /** Saw or heard something, and goes to have a look. */
        SUSPICIOUS,
        /** Has spotted someone and fights them. */
        ALERT,
        /** Lost whom it fought, and looks for them where it last saw them. */
        SEARCHING
    }

    State state = State.CALM;
    /** From 0 to 1 for each player. At 1 the player is spotted. */
    final Map<UUID, Float> suspicion = new HashMap<>();
    /** The player it spotted, while ALERT. */
    @Nullable UUID spotted;
    /** Where to go and look: a noise, or where it last saw someone. */
    @Nullable Vec3 lookAt;
    /** Ticks left of being suspicious or searching. */
    int timer;
    /** Ticks since it last saw the one it spotted. */
    int unseen;
    /** Who gave it a hit that should have killed it before it noticed anything. */
    @Nullable UUID deadlyHit;
    /** What players were last told, so they're only told about changes. */
    State shownState = State.CALM;
    int shownMeter;

    public State state() { return state; }

    @Nullable
    public UUID spotted() { return spotted; }

    @Nullable
    public Vec3 lookAt() { return lookAt; }

    /** The fullest meter: how close it is to spotting someone. */
    public float meter() {
        if (state == State.ALERT) return 1;
        return suspicion.values().stream().max(Float::compare).orElse(0f);
    }

    float of(UUID player) { return suspicion.getOrDefault(player, 0f); }
}
