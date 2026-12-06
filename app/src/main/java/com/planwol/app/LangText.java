package com.planwol.app;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parser for the importable `.lang` text format:
 *
 * <pre>
 * # comment
 * app_name=定时唤醒
 * tab_devices=设备
 * </pre>
 *
 * Keys are identifiers (letters, digits, underscore); values are the remainder of
 * the line. Unknown lines are ignored, so a pack may be partial and fall back to
 * the built-in strings. Pure Java so it can be unit-tested on the JVM.
 */
public final class LangText {
    private LangText() {}

    /** Returns the first malformed line, or null when every line is key=value. */
    public static String invalidLine(String text) {
        if (text == null) return "";
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        for (String rawLine : normalized.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            if (!line.matches("[A-Za-z0-9_]+=.*")) return line;
        }
        return null;
    }

    public static Map<String, String> parse(String text) {
        Map<String, String> result = new LinkedHashMap<>();
        if (text == null) return result;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        for (String rawLine : normalized.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            int index = line.indexOf('=');
            if (index <= 0) continue;
            String key = line.substring(0, index).trim();
            String value = line.substring(index + 1).trim();
            if (!key.matches("[A-Za-z0-9_]+")) continue;
            if (value.isEmpty()) continue;
            result.put(key, value);
        }
        return result;
    }
}
