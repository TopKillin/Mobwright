package com.example.mobwright.skill;

import java.util.List;

/** Lets tests in other folders see what only this folder may see. */
public final class SkillTestAccess {
    public static List<String> targets() { return Targeter.names(); }

    private SkillTestAccess() {}
}
