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
    /** A mob with senses spotted a player. */
    ALERT,
    /** A player right-clicked it. */
    INTERACT,
    /** Another mob sent it a signal. */
    SIGNAL,
    /** Again and again, every few seconds. */
    TIMER,
    /** Only for items: a player right-clicked with it. */
    USE,
    /** Only for items: a player reeled in someone with this fishing rod. */
    HOOK,
    /** Only for items: it was eaten or drunk. */
    CONSUME;

    /** What a skill of a mob can wait for. */
    public static final List<Trigger> FOR_MOBS = Arrays.stream(values()).filter(trigger -> trigger != USE && trigger != HOOK && trigger != CONSUME).toList();
    /** NPCs have no senses, so they never spot anyone. */
    public static final List<Trigger> FOR_NPCS = FOR_MOBS.stream().filter(trigger -> trigger != ALERT).toList();
    /** What a skill of an item can wait for. The item has to be in its slot, like a helmet on a head. */
    public static final List<Trigger> FOR_ITEMS = List.of(ATTACK, HURT, KILL, USE, HOOK, CONSUME, TIMER);

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static List<String> ids(List<Trigger> triggers) { return triggers.stream().map(Trigger::id).toList(); }
}
