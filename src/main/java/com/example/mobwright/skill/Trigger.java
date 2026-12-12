package com.example.mobwright.skill;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** When a skill goes off. The target "other" is whoever is on the other side of the event. */
public enum Trigger {
    /** The mob was just created. */
    SPAWN,
    /** The mob damaged something. */
    ATTACK,
    /** The mob took damage and survived. */
    HURT,
    /** The mob died. */
    DEATH,
    /** The mob killed something. */
    KILL,
    /** The mob started chasing someone. */
    FIGHT,
    /** The mob stopped chasing. */
    CALM,
    /** A player right-clicked it. */
    INTERACT,
    /** Another mob sent it a signal. */
    SIGNAL,
    /** Again and again, every few seconds. */
    TIMER;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static List<String> ids() { return Arrays.stream(values()).map(Trigger::id).toList(); }
}
