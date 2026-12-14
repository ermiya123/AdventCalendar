package com.adventcalendar.command;

import com.adventcalendar.AdventCalendarPlugin;
import com.adventcalendar.gui.AdventMenu;
import com.adventcalendar.manager.AdventManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /advent — open the menu, reload the config, reset claims, show info.
 */
public class AdventCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("open", "reload", "reset", "test", "info", "help");

    private final AdventCalendarPlugin plugin;
    private final AdventManager manager;
    private final AdventMenu menu;

    public AdventCommand(AdventCalendarPlugin plugin, AdventManager manager, AdventMenu menu) {
        this.plugin = plugin;
        this.manager = manager;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            openMenu(sender);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "open" -> openMenu(sender);
            case "reload" -> reload(sender);
            case "reset" -> reset(sender, args);
            case "test" -> test(sender, args);
            case "info" -> info(sender);
            case "help" -> help(sender);
            default -> sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("usage"), null));
        }
        return true;
    }

    private void openMenu(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) {
            sender.sendMessage(manager.resolve(null, manager.getMessage("players-only"), null));
            return;
        }
        if (!sender.hasPermission("adventcalendar.use")) {
            sender.sendMessage(manager.resolve(player, manager.getMessage("no-permission"), null));
            return;
        }
        menu.open(player);
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("adventcalendar.admin")) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("no-permission"), null));
            return;
        }
        plugin.reloadConfig();
        manager.reload();
        sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("reloaded"), null));
    }

    private void reset(CommandSender sender, String[] args) {
        if (!sender.hasPermission("adventcalendar.admin")) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("no-permission"), null));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(manager.resolve(asPlayer(sender), "&#FFAA00 Usage: /advent reset <player> [day]", null));
            return;
        }
        String targetName = args[1];
        UUID uuid = resolveUuid(targetName);
        if (uuid == null) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("player-not-found"), null));
            return;
        }
        if (args.length >= 3) {
            int day;
            try {
                day = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("invalid-day"), null));
                return;
            }
            if (day < 1 || day > 24) {
                sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("invalid-day"), null));
                return;
            }
            plugin.getClaimStore().resetDay(uuid, day);
            String message = manager.getMessage("reset-day")
                    .replace("%player%", targetName)
                    .replace("%day%", String.valueOf(day));
            sender.sendMessage(manager.resolve(asPlayer(sender), message, null));
        } else {
            plugin.getClaimStore().reset(uuid);
            String message = manager.getMessage("reset").replace("%player%", targetName);
            sender.sendMessage(manager.resolve(asPlayer(sender), message, null));
        }
    }

    /**
     * Admin-only test helper. Players can run /advent test <day> for themselves;
     * console or admins testing another player use /advent test <player> <day>.
     */
    private void test(CommandSender sender, String[] args) {
        if (!sender.hasPermission("adventcalendar.admin")) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("no-permission"), null));
            return;
        }

        Player target;
        String dayArgument;
        if (args.length == 2 && sender instanceof Player player) {
            target = player;
            dayArgument = args[1];
        } else if (args.length == 3) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("player-not-found"), null));
                return;
            }
            dayArgument = args[2];
        } else {
            sender.sendMessage(manager.resolve(asPlayer(sender),
                    "&#FFAA00 Usage: /advent test <day> or /advent test <player> <day>", null));
            return;
        }

        int day;
        try {
            day = Integer.parseInt(dayArgument);
        } catch (NumberFormatException e) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("invalid-day"), null));
            return;
        }
        if (day < 1 || day > 24) {
            sender.sendMessage(manager.resolve(asPlayer(sender), manager.getMessage("invalid-day"), null));
            return;
        }

        String feedback = manager.resolve(null, "&#55FF55 Test reward for Day " + day + " delivered to "
                + target.getName() + ". &#AAAAAA(This does not count as a claim.)", null);
        String retiredFeedback = manager.resolve(null,
                "&#FF5555 Test cancelled: the target player is no longer available.", null);
        target.getScheduler().run(plugin, task -> {
            if (manager.testReward(target, day)) {
                sendFeedback(sender, feedback);
            } else {
                sendFeedback(sender, manager.resolve(null,
                        "&#FF5555 Reward test failed; check the target player's message.", null));
            }
        }, () -> sendFeedback(sender, retiredFeedback));
    }

    private void info(CommandSender sender) {
        Player player = asPlayer(sender);
        String[] lines = {
                "&#FFD700 Advent Calendar Info",
                "&#AAAAAA Calendar: &#55FF55%advent_calendar_name%",
                "&#AAAAAA Start: &#55FF55%start_date% &#AAAAAA| End: &#55FF55%end_date%",
                "&#AAAAAA Current day: &#55FF55%advent_day%",
                "&#AAAAAA Your claimed: &#55FF55%advent_claimed%&#AAAAAA/%advent_reward_count%",
                "&#AAAAAA Next reward: &#FFD700Day %advent_next_day% &#AAAAAA(%days_until_next% day(s))"
        };
        for (String line : lines) {
            sender.sendMessage(manager.resolve(player, line, null));
        }
    }

    private void help(CommandSender sender) {
        Player player = asPlayer(sender);
        String[] lines = {
                "&#FFD700 Advent Calendar",
                "&#55FF55/advent &#AAAAAA- open the calendar menu",
                "&#55FF55/advent reload &#AAAAAA- reload the config",
                "&#55FF55/advent reset <player> [day] &#AAAAAA- reset claims",
                "&#55FF55/advent test <day> &#AAAAAA- test your reward (admin)",
                "&#55FF55/advent test <player> <day> &#AAAAAA- test for a player (admin)",
                "&#55FF55/advent info &#AAAAAA- show calendar info"
        };
        for (String line : lines) {
            sender.sendMessage(manager.resolve(player, line, null));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(args[0].toLowerCase())) {
                    result.add(sub);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase().startsWith(args[1].toLowerCase())) {
                    result.add(player.getName());
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("test")) {
            if (sender instanceof Player) {
                addDaySuggestions(result, args[1]);
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase().startsWith(args[1].toLowerCase())) {
                    result.add(player.getName());
                }
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("reset")
                || args[0].equalsIgnoreCase("test"))) {
            addDaySuggestions(result, args[2]);
        }
        return result;
    }

    private void sendFeedback(CommandSender sender, String message) {
        if (sender instanceof Player player) {
            player.getScheduler().run(plugin, task -> player.sendMessage(message), null);
        } else {
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> sender.sendMessage(message));
        }
    }

    private void addDaySuggestions(List<String> result, String prefix) {
        for (int day = 1; day <= 24; day++) {
            String value = String.valueOf(day);
            if (value.startsWith(prefix)) {
                result.add(value);
            }
        }
    }

    private Player asPlayer(CommandSender sender) {
        return sender instanceof Player player ? player : null;
    }

    private UUID resolveUuid(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        if (offline.hasPlayedBefore() || offline.isOnline()) {
            return offline.getUniqueId();
        }
        return null;
    }
}
