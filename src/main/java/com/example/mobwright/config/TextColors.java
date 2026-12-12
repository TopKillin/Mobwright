package com.example.mobwright.config;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/** Turns "&6Golden &lBold" and "&#ff8800Orange" into coloured Minecraft text. Write && for a plain &. */
public final class TextColors {
    public static Component parse(String text) {
        MutableComponent result = Component.empty();
        // Entity names are italic-free by default, so a plain style is enough.
        Style style = Style.EMPTY;
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '&' || i + 1 >= text.length()) {
                part.append(c);
                continue;
            }
            char code = Character.toLowerCase(text.charAt(i + 1));
            if (code == '&') {
                part.append('&');
                i++;
                continue;
            }
            if (code == '#' && text.substring(i).matches("(?s)&#[0-9a-fA-F]{6}.*")) {
                flush(result, part, style);
                style = Style.EMPTY.withColor(TextColor.fromRgb(Integer.parseInt(text.substring(i + 2, i + 8), 16)));
                i += 7;
                continue;
            }
            ChatFormatting format = ChatFormatting.getByCode(code);
            if (format == null) {
                part.append(c);
                continue;
            }
            flush(result, part, style);
            // A colour starts fresh; bold/italic/... add to what is already there.
            style = format == ChatFormatting.RESET ? Style.EMPTY
                    : format.isColor() ? Style.EMPTY.withColor(format) : style.applyFormat(format);
            i++;
        }
        flush(result, part, style);
        return result;
    }

    private static void flush(MutableComponent result, StringBuilder part, Style style) {
        if (part.isEmpty()) return;
        result.append(Component.literal(part.toString()).withStyle(style));
        part.setLength(0);
    }

    private TextColors() {}
}
