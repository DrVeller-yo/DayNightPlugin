package io.github.drveller.daynight;

import io.papermc.paper.world.WorldClock;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Handles /daynight and tab completion.
 */
public final class DayNightCommand implements TabExecutor {

    private static final String PERMISSION_USE = "daynight.use";
    private static final String PERMISSION_SET = "daynight.set";
    private static final String PERMISSION_RELOAD = "daynight.reload";
    private static final long FULL_DAY_TICKS = 24_000L;
    private static final long DAY_TICKS = 12_000L;

    private final DayNightPlugin plugin;

    public DayNightCommand(DayNightPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            this.sendHelp(sender, label);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> this.handleStatus(sender, label, args);
            case "set" -> this.handleSet(sender, label, args);
            case "reset" -> this.handleReset(sender, label, args);
            case "reload" -> this.handleReload(sender);
            default -> this.sendHelp(sender, label);
        }
        return true;
    }

    private void handleStatus(CommandSender sender, String label, String[] args) {
        if (!this.requirePermission(sender, PERMISSION_USE)) {
            return;
        }
        if (args.length > 2) {
            this.send(sender, "world-required", Map.of("label", label, "usage", "status [мир]"));
            return;
        }

        World world = this.resolveWorld(sender, args, 1, label, "status [мир]");
        if (world == null) {
            return;
        }

        WorldClock clock = world.getDefaultClock();
        if (clock == null) {
            this.send(sender, "status-no-clock", Map.of("world", world.getName()));
            return;
        }

        PluginSettings settings = this.plugin.getConfigManager().settings();
        Messages messages = settings.messages();
        WorldLengths lengths = settings.lengthsFor(world.getName());
        long fullTime = world.getFullTime(clock);
        long relativeTime = Math.floorMod(fullTime, FULL_DAY_TICKS);
        boolean daytime = relativeTime < DAY_TICKS;
        float rate = world.getClockRate(clock);

        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("world", world.getName());
        placeholders.put("day", Integer.toString(lengths.daySeconds()));
        placeholders.put("night", Integer.toString(lengths.nightSeconds()));
        placeholders.put("day-minutes", formatMinutes(lengths.daySeconds()));
        placeholders.put("night-minutes", formatMinutes(lengths.nightSeconds()));
        placeholders.put("phase", messages.plain(daytime ? "phase-day" : "phase-night"));
        placeholders.put("time", Long.toString(relativeTime));
        placeholders.put("clock", formatClockTime(relativeTime));
        placeholders.put("rate", String.format(Locale.ROOT, "%.3f", rate));
        placeholders.put("source", messages.plain(settings.hasOverride(world.getName()) ? "source-world" : "source-default"));
        this.send(sender, "status", placeholders);
    }

    private void handleSet(CommandSender sender, String label, String[] args) {
        if (!this.requirePermission(sender, PERMISSION_SET)) {
            return;
        }
        if (args.length < 3) {
            this.sendHelp(sender, label);
            return;
        }

        String target = args[1].toLowerCase(Locale.ROOT);
        if (target.equals("both")) {
            if (args.length < 4 || args.length > 5) {
                this.sendHelp(sender, label);
                return;
            }
            Integer day = this.parseSeconds(sender, args[2]);
            if (day == null) {
                return;
            }
            Integer night = this.parseSeconds(sender, args[3]);
            if (night == null) {
                return;
            }

            String usage = "set both <день> <ночь> [мир]";
            World world = this.resolveWorld(sender, args, 4, label, usage);
            if (world == null) {
                return;
            }

            try {
                this.plugin.getConfigManager().setWorldLengths(world.getName(), day, night);
            } catch (RuntimeException exception) {
                this.sendSaveFailed(sender, exception);
                return;
            }
            this.plugin.getClockService().applyAll();
            WorldLengths lengths = this.plugin.getConfigManager().settings().lengthsFor(world.getName());

            Map<String, String> placeholders = this.lengthPlaceholders(world.getName(), lengths);
            this.send(sender, "set-both", placeholders);
            this.sendWarnings(sender, world);
            return;
        }

        if (!target.equals("day") && !target.equals("night")) {
            this.sendHelp(sender, label);
            return;
        }
        if (args.length > 4) {
            this.sendHelp(sender, label);
            return;
        }

        Integer seconds = this.parseSeconds(sender, args[2]);
        if (seconds == null) {
            return;
        }

        String usage = "set " + target + " <секунды> [мир]";
        World world = this.resolveWorld(sender, args, 3, label, usage);
        if (world == null) {
            return;
        }

        try {
            if (target.equals("day")) {
                this.plugin.getConfigManager().setWorldLengths(world.getName(), seconds, null);
            } else {
                this.plugin.getConfigManager().setWorldLengths(world.getName(), null, seconds);
            }
        } catch (RuntimeException exception) {
            this.sendSaveFailed(sender, exception);
            return;
        }
        this.plugin.getClockService().applyAll();
        WorldLengths lengths = this.plugin.getConfigManager().settings().lengthsFor(world.getName());

        this.send(sender, target.equals("day") ? "set-day" : "set-night", this.lengthPlaceholders(world.getName(), lengths));
        this.sendWarnings(sender, world);
    }

    private void handleReset(CommandSender sender, String label, String[] args) {
        if (!this.requirePermission(sender, PERMISSION_SET)) {
            return;
        }
        if (args.length > 2) {
            this.sendHelp(sender, label);
            return;
        }

        World world = this.resolveWorld(sender, args, 1, label, "reset [мир]");
        if (world == null) {
            return;
        }

        try {
            this.plugin.getConfigManager().resetWorld(world.getName());
        } catch (RuntimeException exception) {
            this.sendSaveFailed(sender, exception);
            return;
        }
        this.plugin.getClockService().applyAll();
        WorldLengths defaults = this.plugin.getConfigManager().settings().defaults();
        this.send(sender, "reset", this.lengthPlaceholders(world.getName(), defaults));
        this.sendWarnings(sender, world);
    }

    private void handleReload(CommandSender sender) {
        if (!this.requirePermission(sender, PERMISSION_RELOAD)) {
            return;
        }

        try {
            this.plugin.getConfigManager().load();
        } catch (RuntimeException exception) {
            this.plugin.getLogger().severe("Could not reload config.yml: " + exception.getMessage());
            this.send(sender, "reload-failed", Map.of());
            return;
        }

        this.plugin.getClockService().applyAll();
        this.send(sender, "reloaded", Map.of("worlds", Integer.toString(this.plugin.getServer().getWorlds().size())));
        if (!this.plugin.getConfigManager().settings().enabled()) {
            this.send(sender, "plugin-disabled", Map.of());
        }
    }

    private Integer parseSeconds(CommandSender sender, String rawValue) {
        try {
            int value = Integer.parseInt(rawValue);
            if (value >= WorldLengths.MIN_SECONDS && value <= WorldLengths.MAX_SECONDS) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // The error message is sent below.
        }

        this.send(sender, "invalid-number", Map.of(
                "min", Integer.toString(WorldLengths.MIN_SECONDS),
                "max", Integer.toString(WorldLengths.MAX_SECONDS)
        ));
        return null;
    }

    private World resolveWorld(CommandSender sender, String[] args, int index, String label, String usage) {
        if (args.length > index) {
            World world = this.findWorld(args[index]);
            if (world == null) {
                this.send(sender, "unknown-world", Map.of("world", args[index]));
            }
            return world;
        }
        if (sender instanceof Player player) {
            return player.getWorld();
        }

        this.send(sender, "world-required", Map.of("label", label, "usage", usage));
        return null;
    }

    private World findWorld(String name) {
        World exact = this.plugin.getServer().getWorld(name);
        if (exact != null) {
            return exact;
        }
        for (World world : this.plugin.getServer().getWorlds()) {
            if (world.getName().equalsIgnoreCase(name)) {
                return world;
            }
        }
        return null;
    }

    private void sendSaveFailed(CommandSender sender, RuntimeException exception) {
        this.plugin.getLogger().severe("Could not save config.yml: " + exception.getMessage());
        this.send(sender, "save-failed", Map.of());
    }

    private void sendWarnings(CommandSender sender, World world) {
        if (!this.plugin.getConfigManager().settings().enabled()) {
            this.send(sender, "plugin-disabled", Map.of());
        }
        if (world.getDefaultClock() == null) {
            this.send(sender, "clock-missing", Map.of("world", world.getName()));
        }
    }

    private Map<String, String> lengthPlaceholders(String worldName, WorldLengths lengths) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("world", worldName);
        placeholders.put("day", Integer.toString(lengths.daySeconds()));
        placeholders.put("night", Integer.toString(lengths.nightSeconds()));
        placeholders.put("day-minutes", formatMinutes(lengths.daySeconds()));
        placeholders.put("night-minutes", formatMinutes(lengths.nightSeconds()));
        return placeholders;
    }

    private void sendHelp(CommandSender sender, String label) {
        this.send(sender, "help", Map.of("label", label));
    }

    private boolean requirePermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        this.send(sender, "no-permission", Map.of());
        return false;
    }

    private void send(CommandSender sender, String key, Map<String, String> placeholders) {
        for (String line : this.plugin.getConfigManager().settings().messages().format(key, placeholders)) {
            sender.sendMessage(line);
        }
    }

    private static String formatMinutes(int seconds) {
        return BigDecimal.valueOf(seconds)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String formatClockTime(long relativeTime) {
        long totalMinutes = Math.floorMod((relativeTime * 1440L) / FULL_DAY_TICKS + 360L, 1440L);
        return String.format(Locale.ROOT, "%02d:%02d", totalMinutes / 60, totalMinutes % 60);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subcommands = new ArrayList<>();
            subcommands.add("help");
            if (sender.hasPermission(PERMISSION_USE)) {
                subcommands.add("status");
            }
            if (sender.hasPermission(PERMISSION_SET)) {
                subcommands.add("set");
                subcommands.add("reset");
            }
            if (sender.hasPermission(PERMISSION_RELOAD)) {
                subcommands.add("reload");
            }
            return filter(subcommands, args[0]);
        }

        String subcommand = args[0].toLowerCase(Locale.ROOT);
        if (subcommand.equals("status") || subcommand.equals("reset")) {
            if (args.length == 2) {
                String permission = subcommand.equals("status") ? PERMISSION_USE : PERMISSION_SET;
                return sender.hasPermission(permission) ? filter(this.worldNames(), args[1]) : List.of();
            }
            return List.of();
        }

        if (!subcommand.equals("set") || !sender.hasPermission(PERMISSION_SET)) {
            return List.of();
        }

        if (args.length == 2) {
            return filter(List.of("day", "night", "both"), args[1]);
        }

        List<String> examples = List.of("600", "300", "900", "1200");
        if (args.length == 3) {
            String target = args[1].toLowerCase(Locale.ROOT);
            return target.equals("day") || target.equals("night") || target.equals("both")
                    ? filter(examples, args[2])
                    : List.of();
        }

        if (args.length == 4) {
            if (args[1].equalsIgnoreCase("both")) {
                return filter(examples, args[3]);
            }
            if (args[1].equalsIgnoreCase("day") || args[1].equalsIgnoreCase("night")) {
                return filter(this.worldNames(), args[3]);
            }
            return List.of();
        }

        if (args.length == 5 && args[1].equalsIgnoreCase("both")) {
            return filter(this.worldNames(), args[4]);
        }
        return List.of();
    }

    private List<String> worldNames() {
        return this.plugin.getServer().getWorlds().stream().map(World::getName).sorted().toList();
    }

    private static List<String> filter(Collection<String> options, String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lowerPrefix))
                .toList();
    }
}
