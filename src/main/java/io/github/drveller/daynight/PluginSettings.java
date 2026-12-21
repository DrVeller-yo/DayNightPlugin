package io.github.drveller.daynight;

import java.util.Map;

/**
 * Immutable snapshot of config.yml.
 */
public record PluginSettings(
        boolean enabled,
        WorldLengths defaults,
        Map<String, WorldLengths> worlds,
        Messages messages
) {

    public PluginSettings {
        worlds = Map.copyOf(worlds);
    }

    public WorldLengths lengthsFor(String worldName) {
        return this.worlds.getOrDefault(worldName, this.defaults);
    }

    public boolean hasOverride(String worldName) {
        return this.worlds.containsKey(worldName);
    }
}
