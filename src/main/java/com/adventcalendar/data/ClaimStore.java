package com.adventcalendar.data;

import com.adventcalendar.AdventCalendarPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persists claimed days per player in {@code claims.yml}, separated by season. */
public class ClaimStore {

    private final AdventCalendarPlugin plugin;
    private final File file;
    private final Map<UUID, Set<Integer>> claims = new HashMap<>();
    private int seasonYear;

    public ClaimStore(AdventCalendarPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "claims.yml");
        load();
    }

    public synchronized void load() {
        claims.clear();
        seasonYear = 0;
        if (!file.exists()) {
            return;
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        seasonYear = config.getInt("season-year", 0);
        ConfigurationSection players = config.getConfigurationSection("players");
        if (players == null) {
            return;
        }
        for (String uuidString : players.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidString);
                Set<Integer> days = new HashSet<>(config.getIntegerList("players." + uuidString));
                claims.put(uuid, days);
            } catch (IllegalArgumentException ignored) {
                // Skip malformed entries.
            }
        }
    }

    /** Activates the calendar season for this year; a new season starts with fresh claims. */
    public synchronized void activateSeason(int year) {
        if (year < 1 || seasonYear == year) {
            return;
        }
        claims.clear();
        seasonYear = year;
        save();
    }

    public synchronized void save() {
        YamlConfiguration config = new YamlConfiguration();
        if (seasonYear > 0) {
            config.set("season-year", seasonYear);
        }
        for (Map.Entry<UUID, Set<Integer>> entry : claims.entrySet()) {
            config.set("players." + entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save claims.yml: " + e.getMessage());
        }
    }

    public synchronized boolean hasClaimed(UUID uuid, int day) {
        return claims.getOrDefault(uuid, Set.of()).contains(day);
    }

    public synchronized void addClaim(UUID uuid, int day) {
        claims.computeIfAbsent(uuid, key -> new HashSet<>()).add(day);
        save();
    }

    public synchronized int count(UUID uuid) {
        return claims.getOrDefault(uuid, Set.of()).size();
    }

    public synchronized boolean reset(UUID uuid) {
        boolean removed = claims.remove(uuid) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    public synchronized boolean resetDay(UUID uuid, int day) {
        Set<Integer> days = claims.get(uuid);
        boolean removed = days != null && days.remove(day);
        if (days != null && days.isEmpty()) {
            claims.remove(uuid);
        }
        if (removed) {
            save();
        }
        return removed;
    }
}
