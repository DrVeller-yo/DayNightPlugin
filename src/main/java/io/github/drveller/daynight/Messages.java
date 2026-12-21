package io.github.drveller.daynight;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Formats configurable messages and replaces placeholders.
 */
public final class Messages {

    private final Map<String, List<String>> texts;
    private final String prefix;

    public Messages(Map<String, List<String>> texts) {
        this.texts = Map.copyOf(texts);
        this.prefix = color(this.texts.getOrDefault("prefix", List.of("")).getFirst());
    }

    public List<String> format(String key, Map<String, String> placeholders) {
        List<String> lines = this.texts.getOrDefault(key, List.of("<missing message: " + key + ">"));
        List<String> result = new ArrayList<>(lines.size());

        for (int i = 0; i < lines.size(); i++) {
            String line = color(applyPlaceholders(lines.get(i), placeholders));
            if (i == 0 && !line.isEmpty()) {
                line = this.prefix + line;
            }
            result.add(line);
        }
        return result;
    }

    /**
     * Returns a message without the prefix. Used for values inside other messages.
     */
    public String plain(String key) {
        List<String> lines = this.texts.getOrDefault(key, List.of(key));
        return color(String.join(" ", lines));
    }

    private static String applyPlaceholders(String text, Map<String, String> placeholders) {
        String result = text;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    private static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
