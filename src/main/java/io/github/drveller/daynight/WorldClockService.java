package io.github.drveller.daynight;

import io.papermc.paper.world.WorldClock;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps each world's clock rate in sync with the configured day and night lengths.
 */
public final class WorldClockService {

    private static final long FULL_DAY_TICKS = 24_000L;
    private static final long DAY_TICKS = 12_000L;
    private static final float VANILLA_RATE = 1.0F;

    private final DayNightPlugin plugin;
    private final ConfigManager configManager;
    private final Set<UUID> managedWorlds = new HashSet<>();
    private BukkitTask task;

    public WorldClockService(DayNightPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    public void start() {
        this.applyAll();
        this.task = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::applyAll, 1L, 1L);
    }

    public void shutdown() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        this.releaseAll();
    }

    /**
     * Applies the current configuration to all loaded worlds.
     * When the plugin is disabled, it returns managed clocks to the vanilla rate.
     */
    public void applyAll() {
        PluginSettings settings = this.configManager.settings();
        if (!settings.enabled()) {
            this.releaseAll();
            return;
        }

        for (World world : this.plugin.getServer().getWorlds()) {
            WorldClock clock = world.getDefaultClock();
            if (clock == null) {
                continue;
            }

            long relativeTime = Math.floorMod(world.getFullTime(clock), FULL_DAY_TICKS);
            boolean daytime = relativeTime < DAY_TICKS;
            float desiredRate = settings.lengthsFor(world.getName()).rateFor(daytime);

            if (Float.compare(world.getClockRate(clock), desiredRate) != 0) {
                world.setClockRate(clock, desiredRate);
            }
            this.managedWorlds.add(world.getUID());
        }
    }

    private void releaseAll() {
        if (this.managedWorlds.isEmpty()) {
            return;
        }

        for (World world : this.plugin.getServer().getWorlds()) {
            if (!this.managedWorlds.contains(world.getUID())) {
                continue;
            }
            WorldClock clock = world.getDefaultClock();
            if (clock != null && Float.compare(world.getClockRate(clock), VANILLA_RATE) != 0) {
                world.setClockRate(clock, VANILLA_RATE);
            }
        }
        this.managedWorlds.clear();
    }
}
