package com.example.mobwright.mob;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.Placeholders;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The bar at the top of the screen, as described in a mob file.
 *
 * @param title     as it's written in the file. Null means the mob's own name
 * @param range     players within this many blocks see it
 * @param darkenSky makes it gloomy while the bar is showing
 */
public record BossBar(@Nullable String title, BossEvent.BossBarColor color, BossEvent.BossBarOverlay style,
                      double range, boolean darkenSky) {
    public static final List<String> COLORS =
            Arrays.stream(BossEvent.BossBarColor.values()).map(color -> color.name().toLowerCase(Locale.ROOT)).toList();

    /** Reads {@code boss-bar: true} or {@code boss-bar: { color: red, segments: 10 }}. Null means no bar. */
    @Nullable
    static BossBar parse(ConfigNode mob) {
        ConfigNode node = mob.get("boss-bar");
        if (node == null) return null;
        if (!node.isMap()) {
            return mob.bool("boss-bar", false)
                    ? new BossBar(null, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS, 32, false) : null;
        }
        String title = node.text("title", null);
        Placeholders.check(node.get("title"));

        String colorName = node.text("color", "red");
        int color = COLORS.indexOf(colorName);
        if (color < 0) {
            node.get("color").error("'" + colorName + "' isn't a boss bar color. Use one of " + String.join(", ", COLORS)
                    + "." + Suggest.closest(colorName, COLORS));
            color = 0;
        }

        int segments = node.integer("segments", 1, 1, 20);
        BossEvent.BossBarOverlay style = switch (segments) {
            case 1 -> BossEvent.BossBarOverlay.PROGRESS;
            case 6 -> BossEvent.BossBarOverlay.NOTCHED_6;
            case 10 -> BossEvent.BossBarOverlay.NOTCHED_10;
            case 12 -> BossEvent.BossBarOverlay.NOTCHED_12;
            case 20 -> BossEvent.BossBarOverlay.NOTCHED_20;
            default -> {
                node.get("segments").error("the game can only split a boss bar into 1, 6, 10, 12 or 20 segments");
                yield BossEvent.BossBarOverlay.PROGRESS;
            }
        };

        BossBar bar = new BossBar(title, BossEvent.BossBarColor.values()[color], style,
                node.number("range", 32, 1, 256), node.bool("darken-sky", false));
        node.finish();
        return bar;
    }
}
