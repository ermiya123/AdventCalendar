package com.adventcalendar.data;

import com.adventcalendar.AdventCalendarPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Persists claimed days per player in {@code claims.yml}.
 * Saved on every claim and on plugin disable (PlugMan-safe).
 */
public class ClaimStore {

    private final AdventCalendarPlugin plugin;
    private final File file;
    private final Map<UUID, Set<Integer>> claims = new HashMap<>();

    public ClaimStore(AdventCalendarPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "claims.yml");
        load();
    }

    public void load() {
        claims.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        if (!config.isConfigurationSection("players")) {
            return;
        }
        for (String uuidString : config.getConfigurationSection("players").getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidString);
                Set<Integer> days = new HashSet<>(config.getIntegerList("players." + uuidString));
                claims.put(uuid, days);
            } catch (IllegalArgumentException ignored) {
                // Skip malformed entries.
            }
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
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

    public boolean hasClaimed(UUID uuid, int day) {
        return claims.getOrDefault(uuid, Set.of()).contains(day);
    }

    public void addClaim(UUID uuid, int day) {
        claims.computeIfAbsent(uuid, key -> new HashSet<>()).add(day);
        save();
    }

    public int count(UUID uuid) {
        return claims.getOrDefault(uuid, Set.of()).size();
    }

    public boolean reset(UUID uuid) {
        boolean removed = claims.remove(uuid) != null;
        save();
        return removed;
    }

    public boolean resetDay(UUID uuid, int day) {
        Set<Integer> days = claims.get(uuid);
        boolean removed = days != null && days.remove(day);
        save();
        return removed;
    }
}
