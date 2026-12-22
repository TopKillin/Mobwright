package com.example.mobwright.effect;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.model.ModelInfo;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * What a model effect looks like: a Blockbench model, or else an item or block.
 *
 * @param model     its name, or empty for the item
 * @param animation what the model plays, or empty for its usual one
 * @param spin      degrees per second
 * @param bright    shown as if it's in full light
 */
public record EffectLook(String model, String animation, ItemStack item, float scale, float spin, Around around, boolean bright) {
    /** What it spins around: the way it's going, from side to side (like a thrown axe), or straight up. */
    public enum Around { FORWARD, SIDE, UP }

    private static final List<String> NEEDS_LOOK = List.of("animation", "scale", "spin", "spin-around", "bright");

    /** Null if there's no model and no item, or if they were wrong. Problems are noted. */
    @Nullable
    public static EffectLook parse(ConfigNode options, GameLookup lookup, boolean flying) {
        if (!options.has("model") && !options.has("item")) {
            for (String key : NEEDS_LOOK) {
                if (!options.has(key)) continue;
                options.get(key).error("'" + key + "' only works together with 'model:' or 'item:'");
                return null;
            }
            return null;
        }
        String model = options.text("model", "");
        ItemStack item = options.has("item") ? lookup.item(options.get("item")) : ItemStack.EMPTY;
        if (!model.isEmpty() && options.has("item")) options.get("item").warn("it already has a model, so the item doesn't show");

        String animation = options.text("animation", "");
        if (!model.isEmpty()) {
            if (!model.matches("[a-z0-9_.-]+")) {
                options.get("model").error("model names can only use small letters, numbers, _ and -, like the file name without .geo.json");
                model = "";
            } else {
                ModelInfo info = lookup.models().check(options.get("model"), model);
                String end = animation.substring(animation.lastIndexOf('.') + 1);
                if (info != null && !animation.isEmpty() && !info.animations().contains(end)) {
                    options.get("animation").warn("the model has no animation called '" + animation + "'." + Suggest.closest(end, info.animations()));
                }
            }
        } else if (!animation.isEmpty()) {
            options.get("animation").warn("only a model can have an animation");
        }

        Around around = !flying ? Around.UP : model.isEmpty() ? Around.SIDE : Around.FORWARD;
        List<String> choices = List.of("forward", "side", "up");
        String chosen = options.text("spin-around", null);
        if (chosen != null && choices.contains(chosen)) around = Around.valueOf(chosen.toUpperCase(Locale.ROOT));
        else if (chosen != null) options.get("spin-around").error("spin-around must be forward, side or up." + Suggest.closest(chosen, choices));
        EffectLook look = new EffectLook(model, animation, item == null ? ItemStack.EMPTY : item, (float) options.number("scale", 1, 0.05, 20),
                (float) options.number("spin", 0, -3600, 3600), around, options.bool("bright", false));
        return look.model.isEmpty() && look.item.isEmpty() ? null : look;
    }
}
