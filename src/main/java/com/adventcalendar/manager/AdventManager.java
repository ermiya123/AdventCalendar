package com.adventcalendar.manager;

import com.adventcalendar.AdventCalendarPlugin;
import com.adventcalendar.data.ClaimStore;
import com.adventcalendar.model.DoorState;
import com.adventcalendar.model.ItemDef;
import com.adventcalendar.model.Reward;
import com.adventcalendar.model.TextureDef;
import com.adventcalendar.util.ItemFactory;
import com.adventcalendar.util.TextUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Core logic: config loading, date math, placeholders, sounds,
 * messages and the claim flow. Fully config-driven.
 */
public class AdventManager {

    public enum ClaimResult {
        CLAIMED,
        ALREADY_CLAIMED,
        NOT_REACHED,
        NOT_STARTED
    }

    private final AdventCalendarPlugin plugin;
    private final ClaimStore claims;
    private final ItemFactory itemFactory;
    private final boolean papiEnabled;

    private String calendarName = "Advent Calendar";
    private MonthDay startMonthDay = MonthDay.of(12, 1);
    private LocalDate startDate = LocalDate.of(2026, 12, 1);
    private ZoneId zone = ZoneId.systemDefault();
    private String menuTitle = "Advent Calendar";
    private int menuSize = 54;
    private Material fillerMaterial = Material.BLACK_STAINED_GLASS_PANE;
    private boolean autoOpenOnJoin = false;
    private ItemDef infoItem;

    private final Map<String, Sound> sounds = new HashMap<>();
    private final Map<String, String> messages = new HashMap<>();
    private final Map<String, TextureDef> textures = new HashMap<>();
    private final Reward[] rewards = new Reward[25];

    public AdventManager(AdventCalendarPlugin plugin) {
        this.plugin = plugin;
        this.claims = plugin.getClaimStore();
        this.itemFactory = new ItemFactory(plugin, this);
        this.papiEnabled = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    }

    // ------------------------------------------------------------------ config

    public void reload() {
        FileConfiguration cfg = plugin.getConfig();

        calendarName = cfg.getString("settings.calendar-name", "Advent Calendar");
        zone = parseZone(cfg.getString("settings.timezone", "Europe/Helsinki"));
        startMonthDay = parseStartMonthDay(cfg.getString("settings.start-date", "12-01"));
        startDate = startMonthDay.atYear(LocalDate.now(zone).getYear());
        claims.activateSeason(startDate.getYear());
        menuTitle = cfg.getString("settings.menu-title", "Advent Calendar");
        menuSize = clampMenuSize(cfg.getInt("settings.menu-size", 54));
        fillerMaterial = parseMaterial(cfg.getString("settings.filler-material", "BLACK_STAINED_GLASS_PANE"),
                Material.BLACK_STAINED_GLASS_PANE);
        autoOpenOnJoin = cfg.getBoolean("settings.auto-open-on-join", false);

        sounds.clear();
        ConfigurationSection soundSection = cfg.getConfigurationSection("settings.sounds");
        if (soundSection != null) {
            for (String key : soundSection.getKeys(false)) {
                Sound sound = parseSound(soundSection.getString(key));
                if (sound != null) {
                    sounds.put(key.toLowerCase(), sound);
                }
            }
        }

        messages.clear();
        ConfigurationSection messageSection = cfg.getConfigurationSection("settings.messages");
        if (messageSection != null) {
            for (String key : messageSection.getKeys(false)) {
                messages.put(key.toLowerCase(), messageSection.getString(key, ""));
            }
        }
        messages.putIfAbsent("already-claimed-today",
                "&#FF5555 You already claimed a reward today. Come back tomorrow!");

        textures.clear();
        ConfigurationSection textureSection = cfg.getConfigurationSection("textures");
        if (textureSection != null) {
            for (String id : textureSection.getKeys(false)) {
                ConfigurationSection texture = textureSection.getConfigurationSection(id);
                if (texture == null) {
                    continue;
                }
                textures.put(id, new TextureDef(texture.getString("value", ""), texture.getString("owner", "")));
            }
        }

        ConfigurationSection infoSection = cfg.getConfigurationSection("menu.info-item");
        infoItem = infoSection != null ? parseItemDef(infoSection, Material.BOOK) : null;

        for (int day = 1; day <= 24; day++) {
            ConfigurationSection section = cfg.getConfigurationSection("rewards." + day);
            rewards[day] = section != null ? parseReward(day, section) : defaultReward(day);
        }
    }

    private Reward parseReward(int day, ConfigurationSection sec) {
        Material material = parseMaterial(sec.getString("material", "CHEST"), Material.CHEST);
        List<ItemDef> items = new ArrayList<>();
        for (Map<?, ?> map : sec.getMapList("items")) {
            items.add(parseItemDefMap(map, material));
        }
        if (items.isEmpty()) {
            items.add(new ItemDef(material, 1, "", List.of(), false, "", "", List.of()));
        }
        return new Reward(
                day,
                sec.getString("display-name", "&#FFD700 Day " + day),
                sec.getStringList("lore"),
                material,
                sec.getString("head-texture-id", ""),
                sec.getString("head-texture", ""),
                sec.getBoolean("enchant-glint", false),
                sec.getStringList("attributes"),
                sec.getString("locked-display-name", "&#FF5555 Day " + day),
                sec.getStringList("locked-lore"),
                sec.getString("locked-head-texture-id", ""),
                sec.getString("locked-head-texture", ""),
                sec.getString("claimed-display-name", "&#55FF55 Day " + day),
                sec.getStringList("claimed-lore"),
                sec.getString("claimed-head-texture-id", ""),
                sec.getString("claimed-head-texture", ""),
                sec.getString("message", ""),
                sec.getStringList("commands"),
                items
        );
    }

    private Reward defaultReward(int day) {
        ItemDef item = new ItemDef(Material.CHEST, 1, "", List.of(), false, "", "", List.of());
        return new Reward(
                day,
                "&#FFD700 Day " + day,
                List.of("&#FFAA00 Click to claim!"),
                Material.CHEST,
                "", "", false, List.of(),
                "&#FF5555 Day " + day,
                List.of("&#AAAAAA Unlocks on: &#FFAA00%unlock_date%"),
                "", "",
                "&#55FF55 Day " + day,
                List.of("&#AAAAAA Already claimed."),
                "", "",
                "", List.of(), List.of(item)
        );
    }

    private ItemDef parseItemDef(ConfigurationSection sec, Material defaultMaterial) {
        return new ItemDef(
                parseMaterial(sec.getString("material", defaultMaterial.name()), defaultMaterial),
                Math.max(1, sec.getInt("amount", 1)),
                sec.getString("display-name", ""),
                sec.getStringList("lore"),
                sec.getBoolean("enchant-glint", false),
                sec.getString("head-texture-id", ""),
                sec.getString("head-texture", ""),
                sec.getStringList("attributes")
        );
    }

    private ItemDef parseItemDefMap(Map<?, ?> map, Material defaultMaterial) {
        return new ItemDef(
                parseMaterial(map.get("material") != null ? String.valueOf(map.get("material")) : defaultMaterial.name(),
                        defaultMaterial),
                Math.max(1, toInt(map.get("amount"), 1)),
                map.get("display-name") != null ? String.valueOf(map.get("display-name")) : "",
                toStringList(map.get("lore")),
                toBoolean(map.get("enchant-glint"), false),
                map.get("head-texture-id") != null ? String.valueOf(map.get("head-texture-id")) : "",
                map.get("head-texture") != null ? String.valueOf(map.get("head-texture")) : "",
                toStringList(map.get("attributes"))
        );
    }

    // ------------------------------------------------------------------ dates

    public int currentDay() {
        refreshSeason();
        long diff = ChronoUnit.DAYS.between(startDate, LocalDate.now(zone));
        return (int) (diff + 1);
    }

    public boolean isStarted() {
        return currentDay() >= 1;
    }

    public LocalDate unlockDate(int day) {
        refreshSeason();
        return startDate.plusDays(day - 1L);
    }

    public long daysUntil(int day) {
        refreshSeason();
        return ChronoUnit.DAYS.between(LocalDate.now(zone), unlockDate(day));
    }

    public DoorState stateOf(Player player, int day) {
        int current = currentDay();
        if (claims.hasClaimed(player.getUniqueId(), day)) {
            return DoorState.CLAIMED;
        }
        if (day > current) {
            return DoorState.LOCKED;
        }
        return DoorState.AVAILABLE;
    }

    public boolean hasClaimedToday(Player player) {
        refreshSeason();
        return claims.claimedOn(player.getUniqueId(), LocalDate.now(zone));
    }

    public boolean isAllClaimed(Player player) {
        return claims.count(player.getUniqueId()) >= 24;
    }

    // ------------------------------------------------------------------ claim

    public ClaimResult tryClaim(Player player, int day) {
        if (day < 1 || day > 24) {
            return ClaimResult.NOT_REACHED;
        }
        Reward reward = rewards[day];
        if (reward == null) {
            return ClaimResult.NOT_REACHED;
        }
        if (!isStarted()) {
            sendMessage(player, "not-started", day);
            playSound(player, "locked");
            return ClaimResult.NOT_STARTED;
        }
        if (claims.hasClaimed(player.getUniqueId(), day)) {
            sendMessage(player, "already-claimed", day);
            playSound(player, "already-claimed");
            return ClaimResult.ALREADY_CLAIMED;
        }
        if (day > currentDay()) {
            sendMessage(player, "not-reached", day);
            playSound(player, "locked");
            return ClaimResult.NOT_REACHED;
        }

        LocalDate today = LocalDate.now(zone);
        if (claims.claimedOn(player.getUniqueId(), today)) {
            sendMessage(player, "already-claimed-today", day);
            playSound(player, "already-claimed");
            return ClaimResult.ALREADY_CLAIMED;
        }

        // Persist the claim before dispatching commands, so re-entrant commands cannot double-claim.
        claims.addClaim(player.getUniqueId(), day, today);
        deliverReward(player, reward, day);
        sendRewardMessage(player, reward, day);

        if (isAllClaimed(player)) {
            sendMessage(player, "finished", day);
            playSound(player, "finished");
        }
        return ClaimResult.CLAIMED;
    }

    /**
     * Gives a configured reward for testing. This deliberately ignores unlock dates,
     * duplicate claims and the daily limit, and never records a claim in claims.yml.
     * Reward item definitions and configured console commands are both executed.
     */
    public boolean testReward(Player player, int day) {
        if (day < 1 || day > 24) {
            return false;
        }
        Reward reward = rewards[day];
        if (reward == null) {
            return false;
        }
        deliverReward(player, reward, day);
        sendRewardMessage(player, reward, day);
        player.sendMessage(resolve(player,
                "&#AAAAAA [Test] This reward was not recorded as a calendar claim.", day));
        return true;
    }

    private void deliverReward(Player player, Reward reward, int day) {
        // Give reward items (overflow drops at the player's feet).
        for (ItemDef def : reward.items()) {
            ItemStack item = itemFactory.buildRewardItem(def, player, day);
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
            for (ItemStack rest : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), rest);
            }
        }

        // Run reward commands as console.
        for (String rawCommand : reward.commands()) {
            if (rawCommand == null || rawCommand.isBlank()) {
                continue;
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), applyPlaceholders(player, rawCommand, day));
        }
    }

    private void sendRewardMessage(Player player, Reward reward, int day) {
        playSound(player, "claim");
        String message = reward.message();
        if (message == null || message.isBlank()) {
            message = getMessage("claim");
        }
        if (message != null && !message.isBlank()) {
            player.sendMessage(resolve(player, message, day));
        }
    }

    // ------------------------------------------------------------------ items

    public ItemStack buildDoorItem(Player player, int day) {
        return itemFactory.buildDoorItem(player, rewards[day], stateOf(player, day));
    }

    public ItemStack buildInfoItem(Player player) {
        if (infoItem == null) {
            return buildFiller();
        }
        return itemFactory.buildRewardItem(infoItem, player, null);
    }

    public ItemStack buildFiller() {
        ItemStack item = new ItemStack(fillerMaterial);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            item.setItemMeta(meta);
        }
        return item;
    }

    // ------------------------------------------------------------- text/utils

    public String resolve(Player player, String text, Integer day) {
        return TextUtil.colorize(applyPlaceholders(player, text, day));
    }

    public List<String> resolve(Player player, List<String> lines, Integer day) {
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(resolve(player, line, day));
        }
        return out;
    }

    public String applyPlaceholders(Player player, String text, Integer day) {
        if (text == null) {
            return "";
        }
        String result = text;
        int current = currentDay();
        boolean hasPlayer = player != null;
        int claimed = hasPlayer ? claims.count(player.getUniqueId()) : 0;

        int nextDay = -1;
        if (hasPlayer) {
            for (int d = 1; d <= 24; d++) {
                if (!claims.hasClaimed(player.getUniqueId(), d)) {
                    nextDay = d;
                    break;
                }
            }
        }
        long daysUntilNext = nextDay > 0 ? Math.max(0, daysUntil(nextDay)) : 0;
        int contextDay = day != null ? day : Math.max(1, Math.min(current, 24));

        result = result.replace("%advent_day%", String.valueOf(Math.max(0, Math.min(current, 24))));
        result = result.replace("%advent_days_remaining%",
                String.valueOf(Math.max(0, ChronoUnit.DAYS.between(LocalDate.now(zone), unlockDate(24)))));
        result = result.replace("%advent_claimed_count%", String.valueOf(claimed));
        result = result.replace("%advent_claimed%", String.valueOf(claimed));
        result = result.replace("%advent_remaining%", String.valueOf(24 - claimed));
        result = result.replace("%advent_next_day%", nextDay > 0 ? String.valueOf(nextDay) : "-");
        result = result.replace("%advent_finished%", String.valueOf(claimed >= 24));
        result = result.replace("%advent_started%", String.valueOf(current >= 1));
        result = result.replace("%advent_calendar_name%", calendarName);
        result = result.replace("%start_date%", startDate.toString());
        result = result.replace("%end_date%", unlockDate(24).toString());
        result = result.replace("%player_name%", hasPlayer ? player.getName() : "Console");
        result = result.replace("%player%", hasPlayer ? player.getName() : "Console");
        result = result.replace("%day%", String.valueOf(contextDay));
        result = result.replace("%days_until%", String.valueOf(Math.max(0, daysUntil(contextDay))));
        result = result.replace("%days_until_next%", String.valueOf(daysUntilNext));
        result = result.replace("%unlock_date%", unlockDate(contextDay).toString());

        if (hasPlayer && papiEnabled) {
            result = PlaceholderAPI.setPlaceholders(player, result);
        }
        return result;
    }

    public void sendMessage(Player player, String key, Integer day) {
        String message = getMessage(key);
        if (message == null || message.isBlank()) {
            return;
        }
        player.sendMessage(resolve(player, message, day));
    }

    public String getMessage(String key) {
        return messages.getOrDefault(key.toLowerCase(), "");
    }

    public void playSound(Player player, String key) {
        Sound sound = sounds.get(key.toLowerCase());
        if (sound == null) {
            return;
        }
        player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
    }

    // ----------------------------------------------------------------- helpers

    /** Re-evaluates the annual calendar at New Year, even if the server stays running. */
    private void refreshSeason() {
        int currentYear = LocalDate.now(zone).getYear();
        LocalDate currentSeasonStart = startMonthDay.atYear(currentYear);
        if (!currentSeasonStart.equals(startDate)) {
            startDate = currentSeasonStart;
            claims.activateSeason(currentYear);
        }
    }

    private MonthDay parseStartMonthDay(String raw) {
        if (raw == null || raw.isBlank()) {
            return MonthDay.of(12, 1);
        }
        String value = raw.trim();
        try {
            // Accept the new recurring MM-dd format and legacy yyyy-MM-dd configs.
            if (value.length() == 10) {
                return MonthDay.from(LocalDate.parse(value));
            }
            return MonthDay.parse("--" + value);
        } catch (DateTimeParseException e) {
            plugin.getLogger().warning("Invalid start-date '" + raw
                    + "' (expected MM-dd or yyyy-MM-dd). Using December 1.");
            return MonthDay.of(12, 1);
        }
    }

    private ZoneId parseZone(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException e) {
            plugin.getLogger().warning("Invalid timezone '" + raw + "'. Using system default.");
            return ZoneId.systemDefault();
        }
    }

    private Material parseMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        try {
            return Material.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid material '" + name + "', using " + fallback.name() + ".");
            return fallback;
        }
    }

    private Sound parseSound(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Sound.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid sound '" + name + "'.");
            return null;
        }
    }

    private int clampMenuSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        return (clamped / 9) * 9;
    }

    private List<String> toStringList(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object element : list) {
                out.add(element == null ? "" : String.valueOf(element));
            }
        } else if (value != null) {
            out.add(String.valueOf(value));
        }
        return out;
    }

    private int toInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                // Fall through to fallback.
            }
        }
        return fallback;
    }

    private boolean toBoolean(Object value, boolean fallback) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value != null) {
            return Boolean.parseBoolean(String.valueOf(value).trim());
        }
        return fallback;
    }

    // ----------------------------------------------------------------- getters

    public LocalDate getStartDate() {
        refreshSeason();
        return startDate;
    }

    public String getMenuTitle() {
        return menuTitle;
    }

    public int getMenuSize() {
        return menuSize;
    }

    public boolean isAutoOpenOnJoin() {
        return autoOpenOnJoin;
    }

    public TextureDef getTexture(String id) {
        return textures.get(id);
    }
}
