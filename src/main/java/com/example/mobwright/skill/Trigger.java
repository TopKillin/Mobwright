package com.example.mobwright.skill;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** When a skill goes off. */
public enum Trigger {
    /** The mob was just created. */
    SPAWN,
    /** The mob damaged something. "target" is the victim. */
    ATTACK,
    /** The mob took damage and survived. "attacker" is who did it, if anyone. */
    HURT,
    /** The mob died. "attacker" is the killer, if anyone. */
    DEATH,
    /** Again and again, every few seconds. */
    TIMER;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static List<String> ids() { return Arrays.stream(values()).map(Trigger::id).toList(); }
}
