package io.github.drveller.daynight;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads and saves config.yml.
 */
public final class ConfigManager {

    private final DayNightPlugin plugin;
    private final YamlConfiguration builtInDefaults;
    private YamlConfiguration config;
    private volatile PluginSettings settings;

    public ConfigManager(DayNightPlugin plugin) {
        this.plugin = plugin;
        this.builtInDefaults = loadBuiltInDefaults(plugin);
    }

    public PluginSettings settings() {
        return this.settings;
    }

    /**
     * Reads config.yml from disk and builds a new snapshot.
     * If the file is invalid, the previous snapshot stays in use.
     */
    public void load() {
        File file = this.configFile();
        if (!file.exists()) {
            this.plugin.saveDefaultConfig();
        }

        YamlConfiguration loaded = new YamlConfiguration();
        try {
            loaded.load(file);
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Could not load config.yml: " + exception.getMessage(), exception);
        }

        boolean enabled = loaded.getBoolean("enabled", this.builtInDefaults.getBoolean("enabled", true));

        int fallbackDay = this.builtInDefaults.getInt("defaults.day-length-seconds", WorldLengths.VANILLA_SECONDS);
        int fallbackNight = this.builtInDefaults.getInt("defaults.night-length-seconds", WorldLengths.VANILLA_SECONDS);
        int day = this.readLength(loaded.get("defaults.day-length-seconds"), fallbackDay, "defaults.day-length-seconds");
        int night = this.readLength(loaded.get("defaults.night-length-seconds"), fallbackNight, "defaults.night-length-seconds");
        WorldLengths defaults = new WorldLengths(day, night);

        Map<String, WorldLengths> worlds = new LinkedHashMap<>();
        for (Map<?, ?> rawEntry : loaded.getMapList("worlds")) {
            Object rawName = rawEntry.get("name");
            if (!(rawName instanceof String name) || name.isBlank()) {
                this.plugin.getLogger().warning("Skipping a worlds entry without a valid 'name'.");
                continue;
            }
            if (worlds.containsKey(name)) {
                this.plugin.getLogger().warning("Skipping duplicate worlds entry for '" + name + "'.");
                continue;
            }

            String basePath = "worlds[" + name + "]";
            int worldDay = this.readLength(rawEntry.get("day-length-seconds"), defaults.daySeconds(), basePath + ".day-length-seconds");
            int worldNight = this.readLength(rawEntry.get("night-length-seconds"), defaults.nightSeconds(), basePath + ".night-length-seconds");
            worlds.put(name, new WorldLengths(worldDay, worldNight));
        }

        PluginSettings newSettings = new PluginSettings(enabled, defaults, worlds, this.loadMessages(loaded));
        this.config = loaded;
        this.settings = newSettings;
    }

    /**
     * Stores day and night lengths for one world and writes config.yml.
     * A null value keeps the current value or takes the default for a new entry.
     */
    public void setWorldLengths(String worldName, Integer daySeconds, Integer nightSeconds) {
        List<Map<String, Object>> entries = this.copyWorldEntries(this.config);
        WorldLengths defaults = this.settings.defaults();
        boolean updated = false;

        for (Map<String, Object> entry : entries) {
            if (worldName.equals(entry.get("name"))) {
                if (daySeconds != null) {
                    entry.put("day-length-seconds", daySeconds);
                }
                if (nightSeconds != null) {
                    entry.put("night-length-seconds", nightSeconds);
                }
                updated = true;
                break;
            }
        }

        if (!updated) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", worldName);
            entry.put("day-length-seconds", daySeconds != null ? daySeconds : defaults.daySeconds());
            entry.put("night-length-seconds", nightSeconds != null ? nightSeconds : defaults.nightSeconds());
            entries.add(entry);
        }

        this.config.set("worlds", entries);
        this.saveConfig();
        this.load();
    }

    /**
     * Removes the world override so the world follows the defaults again.
     */
    public void resetWorld(String worldName) {
        List<Map<String, Object>> entries = this.copyWorldEntries(this.config);
        boolean removed = entries.removeIf(entry -> worldName.equals(entry.get("name")));

        if (removed) {
            this.config.set("worlds", entries);
            this.saveConfig();
        }
        this.load();
    }

    private File configFile() {
        return new File(this.plugin.getDataFolder(), "config.yml");
    }

    private void saveConfig() {
        try {
            this.config.save(this.configFile());
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save config.yml: " + exception.getMessage(), exception);
        }
    }

    private List<Map<String, Object>> copyWorldEntries(YamlConfiguration config) {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Map<?, ?> rawEntry : config.getMapList("worlds")) {
            Map<String, Object> entry = new LinkedHashMap<>();
            for (Map.Entry<?, ?> field : rawEntry.entrySet()) {
                entry.put(String.valueOf(field.getKey()), field.getValue());
            }
            entries.add(entry);
        }
        return entries;
    }

    private int readLength(Object rawValue, int fallback, String path) {
        if (rawValue == null) {
            return fallback;
        }

        long value;
        if (rawValue instanceof Number number) {
            double asDouble = number.doubleValue();
            if (Double.isNaN(asDouble) || Double.isInfinite(asDouble) || asDouble != Math.rint(asDouble)) {
                this.plugin.getLogger().warning("Invalid value for " + path + ": must be a whole number. Using " + fallback + ".");
                return fallback;
            }
            value = number.longValue();
        } else if (rawValue instanceof String text) {
            try {
                value = Long.parseLong(text.trim());
            } catch (NumberFormatException exception) {
                this.plugin.getLogger().warning("Invalid value for " + path + ": must be a whole number. Using " + fallback + ".");
                return fallback;
            }
        } else {
            this.plugin.getLogger().warning("Invalid value for " + path + ": must be a whole number. Using " + fallback + ".");
            return fallback;
        }

        if (value < WorldLengths.MIN_SECONDS || value > WorldLengths.MAX_SECONDS) {
            this.plugin.getLogger().warning("Invalid value for " + path + ": must be between "
                    + WorldLengths.MIN_SECONDS + " and " + WorldLengths.MAX_SECONDS + ". Using " + fallback + ".");
            return fallback;
        }
        return (int) value;
    }

    private Messages loadMessages(YamlConfiguration config) {
        ConfigurationSection custom = config.getConfigurationSection("messages");
        ConfigurationSection fallback = this.builtInDefaults.getConfigurationSection("messages");
        Set<String> keys = new LinkedHashSet<>();

        if (fallback != null) {
            keys.addAll(fallback.getKeys(false));
        }
        if (custom != null) {
            keys.addAll(custom.getKeys(false));
        }

        Map<String, List<String>> texts = new LinkedHashMap<>();
        for (String key : keys) {
            List<String> value = readMessage(custom, key);
            if (value == null) {
                value = readMessage(fallback, key);
            }
            if (value != null) {
                texts.put(key, value);
            }
        }
        return new Messages(texts);
    }

    private static List<String> readMessage(ConfigurationSection section, String key) {
        if (section == null || !section.contains(key)) {
            return null;
        }
        if (section.isList(key)) {
            return List.copyOf(section.getStringList(key));
        }
        if (section.isString(key)) {
            return List.of(section.getString(key, ""));
        }
        return null;
    }

    private static YamlConfiguration loadBuiltInDefaults(DayNightPlugin plugin) {
        YamlConfiguration defaults = new YamlConfiguration();
        try (InputStream stream = plugin.getResource("config.yml")) {
            if (stream != null) {
                defaults.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (IOException | InvalidConfigurationException | RuntimeException exception) {
            plugin.getLogger().warning("Could not read the built-in config.yml: " + exception.getMessage());
        }
        return defaults;
    }
}
