package com.adventcalendar.util;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Color handling: classic {@code &} codes plus hex colors
 * in both {@code &#RRGGBB} and {@code <#RRGGBB>} formats.
 */
public final class TextUtil {

    private static final Pattern HEX_HASH = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern HEX_ANGLE = Pattern.compile("<#([0-9a-fA-F]{6})>");

    private TextUtil() {
    }

    public static String colorize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String result = replaceHex(input, HEX_HASH);
        result = replaceHex(result, HEX_ANGLE);
        return ChatColor.translateAlternateColorCodes('&', result);
    }

    public static List<String> colorize(List<String> input) {
        List<String> out = new ArrayList<>(input.size());
        for (String line : input) {
            out.add(colorize(line));
        }
        return out;
    }

    private static String replaceHex(String input, Pattern pattern) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(builder,
                    Matcher.quoteReplacement(hexColor(matcher.group(1))));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    /** Builds a legacy hex color string (e.g. §x§F§F§D§7§0§0) from "RRGGBB". */
    private static String hexColor(String hex) {
        StringBuilder builder = new StringBuilder("§x");
        for (char c : hex.toCharArray()) {
            builder.append('§').append(c);
        }
        return builder.toString();
    }
}
