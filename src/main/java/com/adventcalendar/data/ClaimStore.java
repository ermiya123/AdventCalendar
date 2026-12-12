package com.adventcalendar.data;

import com.adventcalendar.AdventCalendarPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Persists claimed days and the daily claim limit per player in {@code claims.yml}.
 * Saved on every claim and on plugin disable (PlugMan-safe).
 */
public class ClaimStore {

    private final AdventCalendarPlugin plugin;
    private final File file;
    private final Map<UUID, Set<Integer>> claims = new HashMap<>();
    private final Map<UUID, LastClaim> lastClaims = new HashMap<>();
    private int seasonYear;

    public ClaimStore(AdventCalendarPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "claims.yml");
        load();
    }

    public synchronized void load() {
        claims.clear();
        lastClaims.clear();
        seasonYear = 0;
        if (!file.exists()) {
            return;
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        seasonYear = config.getInt("season-year", 0);
        ConfigurationSection players = config.getConfigurationSection("players");
        if (players != null) {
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

        ConfigurationSection lastClaimSection = config.getConfigurationSection("last-claim");
        if (lastClaimSection != null) {
            for (String uuidString : lastClaimSection.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(uuidString);
                    ConfigurationSection entry = lastClaimSection.getConfigurationSection(uuidString);
                    if (entry != null) {
                        String date = entry.getString("date");
                        if (date != null && !date.isBlank()) {
                            lastClaims.put(uuid, new LastClaim(LocalDate.parse(date.trim()), entry.getInt("day", -1)));
                        }
                    } else {
                        // Read the date-only format written by an earlier development build.
                        String date = lastClaimSection.getString(uuidString);
                        if (date != null && !date.isBlank()) {
                            lastClaims.put(uuid, new LastClaim(LocalDate.parse(date.trim()), -1));
                        }
                    }
                } catch (RuntimeException ignored) {
                    // Skip malformed entries.
                }
            }
        }
    }

    /**
     * Activates the calendar season for this year. Old-format claim files without
     * a season year are retained for backwards compatibility; later seasons start fresh.
     */
    public synchronized void activateSeason(int year) {
        if (year < 1 || seasonYear == year) {
            return;
        }
        if (seasonYear != 0) {
            claims.clear();
            lastClaims.clear();
        }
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
        for (Map.Entry<UUID, LastClaim> entry : lastClaims.entrySet()) {
            String path = "last-claim." + entry.getKey();
            config.set(path + ".date", entry.getValue().date().toString());
            config.set(path + ".day", entry.getValue().day());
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

    /** Records a reward claim and the date/day for the one-claim-per-day rule. */
    public synchronized void addClaim(UUID uuid, int day, LocalDate date) {
        claims.computeIfAbsent(uuid, key -> new HashSet<>()).add(day);
        lastClaims.put(uuid, new LastClaim(date, day));
        save();
    }

    /** Whether the player already claimed a reward on the given date. */
    public synchronized boolean claimedOn(UUID uuid, LocalDate date) {
        LastClaim lastClaim = lastClaims.get(uuid);
        return lastClaim != null && date.equals(lastClaim.date());
    }

    public synchronized int count(UUID uuid) {
        return claims.getOrDefault(uuid, Set.of()).size();
    }

    public synchronized boolean reset(UUID uuid) {
        boolean removedClaims = claims.remove(uuid) != null;
        boolean removedLastClaim = lastClaims.remove(uuid) != null;
        if (removedClaims || removedLastClaim) {
            save();
        }
        return removedClaims || removedLastClaim;
    }

    public synchronized boolean resetDay(UUID uuid, int day) {
        Set<Integer> days = claims.get(uuid);
        boolean removed = days != null && days.remove(day);
        if (days != null && days.isEmpty()) {
            claims.remove(uuid);
        }

        LastClaim lastClaim = lastClaims.get(uuid);
        boolean removedDailyLock = lastClaim != null && lastClaim.day() == day;
        if (removedDailyLock) {
            lastClaims.remove(uuid);
        }
        if (removed || removedDailyLock) {
            save();
        }
        return removed || removedDailyLock;
    }

    private record LastClaim(LocalDate date, int day) {
    }
}
