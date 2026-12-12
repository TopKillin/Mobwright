package com.example.mobwright.faction;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.TextColors;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One group from config/mobwright/factions. Every player has a reputation with it, from -100 to 100.
 *
 * @param enemies      factions its members fight
 * @param start        the reputation of a player it has never met
 * @param hostileBelow members attack players with less reputation than this
 * @param friendlyFrom players with at least this much are friends
 * @param onHurt       what a player's reputation changes by for hurting a member
 * @param onKill       the same for killing one
 * @param onEnemyKill  the same for killing a member of an enemy faction
 */
public record Faction(String id, String file, Component name, Set<String> enemies, int start, int hostileBelow,
                      int friendlyFrom, int onHurt, int onKill, int onEnemyKill) {
    public static final int MIN = -100;
    public static final int MAX = 100;

    public enum Standing { HOSTILE, NEUTRAL, FRIENDLY }

    public Standing standingAt(int reputation) {
        if (reputation < hostileBelow) return Standing.HOSTILE;
        return reputation >= friendlyFrom ? Standing.FRIENDLY : Standing.NEUTRAL;
    }

    /** Reads one faction. Problems are noted on the node, and then the result must not be used. */
    @Nullable
    public static Faction parse(String id, ConfigNode node, GameLookup lookup) {
        if (!node.isMap()) {
            node.error("a faction needs options under it, like 'name: Townsfolk'");
            return null;
        }
        Set<String> enemies = new LinkedHashSet<>();
        for (ConfigNode enemy : node.items("enemies")) {
            String name = enemy.asText();
            if (id.equals(name)) enemy.error("a faction can't be its own enemy");
            else if (name != null) {
                enemies.add(name);
                lookup.addFactionReference(enemy, name);
            }
        }
        Faction faction = new Faction(id, node.file(), TextColors.parse(node.text("name", id)), Set.copyOf(enemies),
                node.integer("start", 0, MIN, MAX), node.integer("hostile-below", -50, MIN, MAX),
                node.integer("friendly-from", 50, MIN, MAX), node.integer("on-hurt", -5, -200, 200),
                node.integer("on-kill", -20, -200, 200), node.integer("on-enemy-kill", 0, -200, 200));
        if (faction.friendlyFrom() < faction.hostileBelow()) node.error("friendly-from has to be higher than hostile-below");
        node.finish();
        return faction;
    }
}
