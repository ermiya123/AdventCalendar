package com.adventcalendar.manager;

import com.adventcalendar.AdventCalendarPlugin;
import com.adventcalendar.data.ClaimStore;
import com.adventcalendar.integration.SlimefunSupport;
import com.adventcalendar.integration.VaultEconomy;
import com.adventcalendar.model.DoorState;
import com.adventcalendar.model.ItemDef;
import com.adventcalendar.model.Reward;
import com.adventcalendar.model.SlimefunItemDef;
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
        NOT_STARTED,
        NOT_CONFIGURED,
        INTEGRATION_UNAVAILABLE
    }

    private final AdventCalendarPlugin plugin;
    private final ClaimStore claims;
    private final ItemFactory itemFactory;
    private final SlimefunSupport slimefunSupport = new SlimefunSupport();
    private final VaultEconomy vaultEconomy = new VaultEconomy();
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
    private String rewardNameFormat = "&#FFD700Day %day%";
    private String lockedRewardNameFormat = "&#FF5555Day %day%";
    private String claimedRewardNameFormat = "&#55FF55Day %day% &7(Claimed)";
    private String rewardLoreHeader = "&#AAAAAA Rewards:";
    private String rewardLoreItemFormat = "&#777777- &#FFFFFF%amount%x %item_name%";
    private String rewardLoreMoneyFormat = "&#FFD700Money reward: &#55FF55%money%";
    private String rewardLoreClaimFormat = "&#FFAA00 Click to claim!";
    private String moneyPrefix = "$";
    private String moneySuffix = "";
    private String moneyDecimalFormat = "0.##";
    private boolean compactMoney = true;

    private final Map<String, String> moneySuffixes = new HashMap<>();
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
        loadMoneySettings(cfg);
        loadRewardFormatSettings(cfg);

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
        messages.putIfAbsent("not-configured", "&#AAAAAA This calendar day does not have a reward configured yet.");
        messages.putIfAbsent("slimefun-unavailable", "&#FF5555 Slimefun is not available; this reward cannot be claimed.");
        messages.putIfAbsent("slimefun-item-not-found", "&#FF5555 Slimefun item '%id%' was not found.");
        messages.putIfAbsent("economy-unavailable", "&#FF5555 No Vault economy provider is available.");
        messages.putIfAbsent("economy-deposit-failed", "&#FF5555 The money reward could not be deposited.");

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
            rewards[day] = section != null ? parseReward(day, section) : null;
        }
    }

    private Reward parseReward(int day, ConfigurationSection sec) {
        Material material = parseMaterial(sec.getString("material", "CHEST"), Material.CHEST);
        List<ItemDef> items = new ArrayList<>();
        for (Map<?, ?> map : sec.getMapList("items")) {
            items.add(parseItemDefMap(map, material));
        }

        List<SlimefunItemDef> slimefunItems = parseSlimefunItems(sec);
        return new Reward(
                day,
                rewardSetting(sec, "display-name", rewardNameFormat),
                sec.getStringList("lore"),
                material,
                sec.getString("head-texture-id", ""),
                sec.getString("head-texture", ""),
                sec.getBoolean("enchant-glint", false),
                sec.getStringList("attributes"),
                rewardSetting(sec, "locked-display-name", lockedRewardNameFormat),
                sec.getStringList("locked-lore"),
                sec.getString("locked-head-texture-id", ""),
                sec.getString("locked-head-texture", ""),
                rewardSetting(sec, "claimed-display-name", claimedRewardNameFormat),
                sec.getStringList("claimed-lore"),
                sec.getString("claimed-head-texture-id", ""),
                sec.getString("claimed-head-texture", ""),
                sec.getString("message", ""),
                sec.getStringList("commands"),
                items,
                slimefunItems,
                parseMoney(sec.get("money"))
        );
    }

    private String rewardSetting(ConfigurationSection section, String path, String fallback) {
        String configured = section.getString(path);
        return configured == null ? fallback : configured;
    }

    private List<SlimefunItemDef> parseSlimefunItems(ConfigurationSection rewardSection) {
        List<SlimefunItemDef> result = new ArrayList<>();
        Object configured = rewardSection.get("slimefun-items");
        if (configured instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> map) {
                    Object rawId = map.containsKey("id") ? map.get("id") : map.get("item-id");
                    if (rawId == null || String.valueOf(rawId).isBlank()) {
                        continue;
                    }
                    result.add(new SlimefunItemDef(String.valueOf(rawId).trim(),
                            Math.max(1, toInt(map.get("amount"), 1))));
                } else if (entry != null) {
                    String[] parts = String.valueOf(entry).trim().split(":", 2);
                    if (!parts[0].isBlank()) {
                        int amount = parts.length == 2 ? toInt(parts[1], 1) : 1;
                        result.add(new SlimefunItemDef(parts[0].trim(), Math.max(1, amount)));
                    }
                }
            }
        } else if (configured instanceof ConfigurationSection section) {
            for (String id : section.getKeys(false)) {
                result.add(new SlimefunItemDef(id, Math.max(1, section.getInt(id, 1))));
            }
        } else if (configured instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && !String.valueOf(entry.getKey()).isBlank()) {
                    result.add(new SlimefunItemDef(String.valueOf(entry.getKey()).trim(),
                            Math.max(1, toInt(entry.getValue(), 1))));
                }
            }
        }
        return result;
    }

    private BigDecimal parseMoney(Object raw) {
        if (raw == null) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal amount = new BigDecimal(String.valueOf(raw).trim());
            if (amount.signum() < 0) {
                plugin.getLogger().warning("Reward money cannot be negative; treating it as zero.");
                return BigDecimal.ZERO;
            }
            return amount;
        } catch (NumberFormatException e) {
            plugin.getLogger().warning("Invalid reward money amount '" + raw + "'; treating it as zero.");
            return BigDecimal.ZERO;
        }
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
        if (day < 1 || day > 24 || rewards[day] == null) {
            return DoorState.LOCKED;
        }
        int current = currentDay();
        if (claims.hasClaimed(player.getUniqueId(), day)) {
            return DoorState.CLAIMED;
        }
        if (day > current) {
            return DoorState.LOCKED;
        }
        return DoorState.AVAILABLE;
    }

    public int configuredRewardCount() {
        int count = 0;
        for (int day = 1; day <= 24; day++) {
            if (rewards[day] != null) {
                count++;
            }
        }
        return count;
    }

    private int claimedConfiguredCount(Player player) {
        int count = 0;
        for (int day = 1; day <= 24; day++) {
            if (rewards[day] != null && claims.hasClaimed(player.getUniqueId(), day)) {
                count++;
            }
        }
        return count;
    }

    public boolean isAllClaimed(Player player) {
        int total = configuredRewardCount();
        return total > 0 && claimedConfiguredCount(player) >= total;
    }

    // ------------------------------------------------------------------ claim

    public ClaimResult tryClaim(Player player, int day) {
        if (day < 1 || day > 24) {
            return ClaimResult.NOT_REACHED;
        }
        Reward reward = rewards[day];
        if (reward == null) {
            sendMessage(player, "not-configured", day);
            return ClaimResult.NOT_CONFIGURED;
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

        List<ItemStack> rewardItems = prepareRewardItems(player, reward, day);
        if (rewardItems == null || !depositMoney(player, reward, day)) {
            return ClaimResult.INTEGRATION_UNAVAILABLE;
        }

        // Persist before running configured console commands to prevent re-entrant claims.
        claims.addClaim(player.getUniqueId(), day);
        deliverPreparedReward(player, reward, day, rewardItems);
        sendRewardMessage(player, reward, day);

        if (isAllClaimed(player)) {
            sendMessage(player, "finished", day);
            playSound(player, "finished");
        }
        return ClaimResult.CLAIMED;
    }

    /**
     * Gives a configured reward for testing. This deliberately ignores unlock dates
     * and duplicate claims, and never records a claim in claims.yml.
     */
    public boolean testReward(Player player, int day) {
        if (day < 1 || day > 24) {
            return false;
        }
        Reward reward = rewards[day];
        if (reward == null) {
            sendMessage(player, "not-configured", day);
            return false;
        }
        List<ItemStack> rewardItems = prepareRewardItems(player, reward, day);
        if (rewardItems == null || !depositMoney(player, reward, day)) {
            return false;
        }
        deliverPreparedReward(player, reward, day, rewardItems);
        sendRewardMessage(player, reward, day);
        player.sendMessage(resolve(player,
                "&#AAAAAA [Test] This reward was not recorded as a calendar claim.", day));
        return true;
    }

    /** Builds all item stacks before any claim is recorded or money is deposited. */
    private List<ItemStack> prepareRewardItems(Player player, Reward reward, int day) {
        List<ItemStack> result = new ArrayList<>();
        for (ItemDef def : reward.items()) {
            result.add(itemFactory.buildRewardItem(def, player, day));
        }

        if (!reward.slimefunItems().isEmpty() && !slimefunSupport.isAvailable()) {
            sendMessage(player, "slimefun-unavailable", day);
            return null;
        }
        for (SlimefunItemDef def : reward.slimefunItems()) {
            ItemStack item = slimefunSupport.createItem(def.id(), def.amount());
            if (item == null) {
                plugin.getLogger().warning("Slimefun reward item ID was not found or could not be loaded: " + def.id());
                sendIntegrationMessage(player, "slimefun-item-not-found", day, def.id());
                return null;
            }
            result.add(item);
        }
        return result;
    }

    private boolean depositMoney(Player player, Reward reward, int day) {
        if (reward.money().signum() <= 0) {
            return true;
        }
        if (!vaultEconomy.isAvailable()) {
            sendMessage(player, "economy-unavailable", day);
            return false;
        }
        if (!vaultEconomy.deposit(player, reward.money())) {
            plugin.getLogger().warning("Could not deposit reward money for " + player.getName()
                    + " on calendar day " + day + ".");
            sendMessage(player, "economy-deposit-failed", day);
            return false;
        }
        return true;
    }

    private void sendIntegrationMessage(Player player, String key, int day, String itemId) {
        String message = getMessage(key).replace("%id%", itemId).replace("%slimefun_id%", itemId);
        player.sendMessage(resolve(player, message, day));
    }

    private void deliverPreparedReward(Player player, Reward reward, int day, List<ItemStack> rewardItems) {
        for (ItemStack item : rewardItems) {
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
        if (day < 1 || day > 24 || rewards[day] == null) {
            return itemFactory.buildUnconfiguredDoor(player, day);
        }
        return itemFactory.buildDoorItem(player, rewards[day], stateOf(player, day));
    }

    public String getSlimefunDisplayName(String id) {
        return slimefunSupport.displayName(id);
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
        int totalRewards = configuredRewardCount();
        int claimed = hasPlayer ? claimedConfiguredCount(player) : 0;
        int contextDay = day != null ? day : Math.max(1, Math.min(current, 24));
        Reward contextReward = contextDay >= 1 && contextDay <= 24 ? rewards[contextDay] : null;
        BigDecimal contextMoney = contextReward == null ? BigDecimal.ZERO : contextReward.money();

        int nextDay = -1;
        if (hasPlayer) {
            for (int d = 1; d <= 24; d++) {
                if (rewards[d] != null && !claims.hasClaimed(player.getUniqueId(), d)) {
                    nextDay = d;
                    break;
                }
            }
        }
        long daysUntilNext = nextDay > 0 ? Math.max(0, daysUntil(nextDay)) : 0;

        result = result.replace("%advent_day%", String.valueOf(Math.max(0, Math.min(current, 24))));
        result = result.replace("%advent_days_remaining%",
                String.valueOf(Math.max(0, ChronoUnit.DAYS.between(LocalDate.now(zone), unlockDate(24)))));
        result = result.replace("%advent_reward_count%", String.valueOf(totalRewards));
        result = result.replace("%advent_claimed_count%", String.valueOf(claimed));
        result = result.replace("%advent_claimed%", String.valueOf(claimed));
        result = result.replace("%advent_remaining%", String.valueOf(Math.max(0, totalRewards - claimed)));
        result = result.replace("%advent_next_day%", nextDay > 0 ? String.valueOf(nextDay) : "-");
        result = result.replace("%advent_finished%", String.valueOf(hasPlayer && isAllClaimed(player)));
        result = result.replace("%money_amount%", contextMoney.stripTrailingZeros().toPlainString());
        result = result.replace("%money_raw%", contextMoney.stripTrailingZeros().toPlainString());
        result = result.replace("%money%", formatMoney(contextMoney));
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

    public String getRewardLoreHeader() {
        return rewardLoreHeader == null || rewardLoreHeader.isBlank() ? null : rewardLoreHeader;
    }

    /** Formats one automatically listed Vanilla or Slimefun reward item. */
    public String formatRewardItemLore(int amount, String itemName, String itemId, String itemType) {
        if (rewardLoreItemFormat == null || rewardLoreItemFormat.isBlank()) {
            return null;
        }
        return rewardLoreItemFormat
                .replace("%amount%", String.valueOf(amount))
                .replace("%item_name%", itemName == null ? "" : itemName)
                .replace("%item_id%", itemId == null ? "" : itemId)
                .replace("%item_type%", itemType == null ? "" : itemType);
    }

    public String getRewardLoreClaimLine() {
        return rewardLoreClaimFormat == null || rewardLoreClaimFormat.isBlank() ? null : rewardLoreClaimFormat;
    }

    /** Builds the configured automatic lore line for a positive money reward. */
    public String getMoneyLoreLine(int day) {
        Reward reward = day >= 1 && day <= 24 ? rewards[day] : null;
        if (reward == null || reward.money().signum() <= 0
                || rewardLoreMoneyFormat == null || rewardLoreMoneyFormat.isBlank()) {
            return null;
        }
        return rewardLoreMoneyFormat;
    }

    private String formatMoney(BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount;
        String compactSuffix = "";
        if (compactMoney) {
            BigDecimal absolute = value.abs();
            if (absolute.compareTo(new BigDecimal("1000000000000")) >= 0) {
                value = value.divide(new BigDecimal("1000000000000"), 12, RoundingMode.HALF_UP);
                compactSuffix = moneySuffixes.getOrDefault("trillion", "T");
            } else if (absolute.compareTo(new BigDecimal("1000000000")) >= 0) {
                value = value.divide(new BigDecimal("1000000000"), 12, RoundingMode.HALF_UP);
                compactSuffix = moneySuffixes.getOrDefault("billion", "B");
            } else if (absolute.compareTo(new BigDecimal("1000000")) >= 0) {
                value = value.divide(new BigDecimal("1000000"), 12, RoundingMode.HALF_UP);
                compactSuffix = moneySuffixes.getOrDefault("million", "M");
            } else if (absolute.compareTo(new BigDecimal("1000")) >= 0) {
                value = value.divide(new BigDecimal("1000"), 12, RoundingMode.HALF_UP);
                compactSuffix = moneySuffixes.getOrDefault("thousand", "K");
            }
        }

        DecimalFormat decimalFormat = new DecimalFormat(moneyDecimalFormat,
                DecimalFormatSymbols.getInstance(Locale.US));
        decimalFormat.setRoundingMode(RoundingMode.HALF_UP);
        if (!moneyDecimalFormat.contains(",")) {
            decimalFormat.setGroupingUsed(false);
        }
        return moneyPrefix + decimalFormat.format(value) + compactSuffix + moneySuffix;
    }

    public void playSound(Player player, String key) {
        Sound sound = sounds.get(key.toLowerCase());
        if (sound == null) {
            return;
        }
        player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
    }

    // ----------------------------------------------------------------- helpers

    private void loadRewardFormatSettings(FileConfiguration cfg) {
        rewardNameFormat = cfg.getString("settings.reward-display.name", "&#FFD700Day %day%");
        lockedRewardNameFormat = cfg.getString("settings.reward-display.locked-name", "&#FF5555Day %day%");
        claimedRewardNameFormat = cfg.getString("settings.reward-display.claimed-name",
                "&#55FF55Day %day% &7(Claimed)");

        rewardLoreHeader = cfg.getString("settings.reward-lore.header", "&#AAAAAA Rewards:");
        rewardLoreItemFormat = cfg.getString("settings.reward-lore.item-format",
                "&#777777- &#FFFFFF%amount%x %item_name%");
        // Keep reading the old path so existing servers retain their custom money line after updating.
        String legacyMoneyFormat = cfg.getString("settings.money.lore-format",
                "&#FFD700Money reward: &#55FF55%money%");
        rewardLoreMoneyFormat = cfg.getString("settings.reward-lore.money-format", legacyMoneyFormat);
        rewardLoreClaimFormat = cfg.getString("settings.reward-lore.claim-format", "&#FFAA00 Click to claim!");
    }

    private void loadMoneySettings(FileConfiguration cfg) {
        moneyPrefix = cfg.getString("settings.money.prefix", "$");
        moneySuffix = cfg.getString("settings.money.suffix", "");
        compactMoney = cfg.getBoolean("settings.money.compact", true);
        moneyDecimalFormat = cfg.getString("settings.money.decimal-format", "0.##");
        try {
            new DecimalFormat(moneyDecimalFormat, DecimalFormatSymbols.getInstance(Locale.US));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid settings.money.decimal-format; using 0.##.");
            moneyDecimalFormat = "0.##";
        }

        moneySuffixes.clear();
        moneySuffixes.put("thousand", "K");
        moneySuffixes.put("million", "M");
        moneySuffixes.put("billion", "B");
        moneySuffixes.put("trillion", "T");
        ConfigurationSection suffixSection = cfg.getConfigurationSection("settings.money.compact-suffixes");
        if (suffixSection != null) {
            for (String key : List.of("thousand", "million", "billion", "trillion")) {
                moneySuffixes.put(key, suffixSection.getString(key, moneySuffixes.get(key)));
            }
        }
    }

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
