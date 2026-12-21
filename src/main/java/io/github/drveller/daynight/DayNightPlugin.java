package io.github.drveller.daynight;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class DayNightPlugin extends JavaPlugin {

    private ConfigManager configManager;
    private WorldClockService clockService;

    @Override
    public void onEnable() {
        this.saveDefaultConfig();
        this.configManager = new ConfigManager(this);
        this.configManager.load();

        this.clockService = new WorldClockService(this, this.configManager);
        this.clockService.start();

        PluginCommand command = this.getCommand("daynight");
        if (command == null) {
            this.getLogger().severe("Command 'daynight' is missing from plugin.yml.");
            return;
        }
        DayNightCommand executor = new DayNightCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    @Override
    public void onDisable() {
        if (this.clockService != null) {
            this.clockService.shutdown();
        }
    }

    public ConfigManager getConfigManager() {
        return this.configManager;
    }

    public WorldClockService getClockService() {
        return this.clockService;
    }
}
