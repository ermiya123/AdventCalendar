package com.adventcalendar.util;

import com.adventcalendar.AdventCalendarPlugin;
import com.adventcalendar.manager.AdventManager;
import com.adventcalendar.model.DoorState;
import com.adventcalendar.model.ItemDef;
import com.adventcalendar.model.Reward;
import com.adventcalendar.model.SlimefunItemDef;
import com.adventcalendar.model.TextureDef;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;

import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Builds door items and reward items from config data:
 * display name, lore, enchant glint, attributes and head textures.
 */
public class ItemFactory {

    private final AdventCalendarPlugin plugin;
    private final AdventManager manager;

    public ItemFactory(AdventCalendarPlugin plugin, AdventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /** Builds the door item for a day in the given state. */
    public ItemStack buildDoorItem(Player player, Reward reward, DoorState state) {
        String name;
        List<String> lore;
        String textureId;
        String directTexture;
        boolean glint;
        Material material;
        switch (state) {
            case CLAIMED -> {
                name = reward.claimedDisplayName();
                lore = reward.claimedLore();
                textureId = reward.claimedHeadTextureId();
                directTexture = reward.claimedHeadTexture();
                glint = false;
                material = reward.material();
            }
            case LOCKED -> {
                name = reward.lockedDisplayName();
                lore = reward.lockedLore();
                textureId = reward.lockedHeadTextureId();
                directTexture = reward.lockedHeadTexture();
                glint = false;
                material = Material.BARRIER;
            }
            default -> {
                name = reward.displayName();
                lore = reward.lore();
                textureId = reward.headTextureId();
                directTexture = reward.headTexture();
                glint = reward.glint();
                material = reward.material();
            }
        }
        String resolvedName = manager.resolve(player, name, reward.day());
        lore = appendRewardSummary(player, reward, lore);
        if (state == DoorState.AVAILABLE) {
            lore = withClaimGuidance(lore);
            if (manager.hasClaimedToday(player)) {
                lore = withDailyLimitNotice(lore);
                glint = false;
            }
        }
        List<String> resolvedLore = manager.resolve(player, lore, reward.day());
        return buildItem(material, resolvedName, resolvedLore, glint, reward.attributes(),
                textureId, directTexture, "door_day_" + reward.day());
    }

    /** Builds a neutral, non-claimable slot when no reward is configured for a day. */
    public ItemStack buildUnconfiguredDoor(Player player, int day) {
        String displayName = manager.resolve(player, "&7Day " + Math.max(1, day) + " &8- Not configured", null);
        List<String> lore = List.of(manager.resolve(player,
                "&8Add this day under &7rewards.\"" + Math.max(1, day) + "\"&8 in config.yml.", null));
        return buildItem(Material.LIGHT_GRAY_STAINED_GLASS_PANE, displayName, lore, false,
                List.of(), "", "", "unconfigured_day_" + day);
    }

    private List<String> appendRewardSummary(Player player, Reward reward, List<String> existingLore) {
        List<String> result = existingLore == null ? new ArrayList<>() : new ArrayList<>(existingLore);
        List<String> summary = new ArrayList<>();
        boolean hasItems = !reward.items().isEmpty() || !reward.slimefunItems().isEmpty();
        if (hasItems) {
            summary.add("&#AAAAAA Rewards:");
            for (ItemDef item : reward.items()) {
                String name = item.displayName() == null || item.displayName().isBlank()
                        ? humanize(item.material()) : item.displayName();
                summary.add("&#777777- &#FFFFFF" + item.amount() + "x " + name);
            }
            for (SlimefunItemDef item : reward.slimefunItems()) {
                summary.add("&#777777- &#FFFFFF" + item.amount() + "x "
                        + manager.getSlimefunDisplayName(item.id()));
            }
        }
        String moneyLine = manager.getMoneyLoreLine(player, reward.day());
        if (moneyLine != null && !moneyLine.isBlank()) {
            summary.add(moneyLine);
        }
        if (summary.isEmpty()) {
            return result;
        }

        int insertAt = result.size();
        for (int i = 0; i < result.size(); i++) {
            String line = result.get(i);
            if (line != null && line.toLowerCase(Locale.ROOT).contains("click to claim")) {
                insertAt = i;
                break;
            }
        }
        result.addAll(insertAt, summary);
        return result;
    }

    private String humanize(Material material) {
        StringBuilder name = new StringBuilder();
        for (String word : material.name().toLowerCase(Locale.ROOT).split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (name.length() > 0) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }

    /** Adds the one-reward-per-day instructions even to an older existing config.yml. */
    private List<String> withClaimGuidance(List<String> lore) {
        List<String> result = lore == null ? new ArrayList<>() : new ArrayList<>(lore);
        String claimLine = "&#AAAAAA Claim this door to receive its reward.";
        String limitLine = "&#FFAA00 Limit: 1 reward can be claimed per day.";
        boolean hasClaimLine = result.stream().filter(line -> line != null)
                .map(line -> line.toLowerCase(Locale.ROOT))
                .anyMatch(line -> line.contains("claim this door to receive its reward"));
        boolean hasLimitLine = result.stream().filter(line -> line != null)
                .map(line -> line.toLowerCase(Locale.ROOT))
                .anyMatch(line -> line.contains("1 reward") && line.contains("per day"));

        int insertAt = result.size();
        for (int i = 0; i < result.size(); i++) {
            String line = result.get(i);
            if (line != null && line.toLowerCase(Locale.ROOT).contains("click to claim")) {
                insertAt = i;
                break;
            }
        }
        if (!hasClaimLine) {
            result.add(insertAt++, claimLine);
        }
        if (!hasLimitLine) {
            result.add(insertAt, limitLine);
        }
        return result;
    }

    /** Shows why other available doors cannot be claimed after today's reward was taken. */
    private List<String> withDailyLimitNotice(List<String> lore) {
        List<String> result = new ArrayList<>(lore);
        boolean alreadyExplained = result.stream().filter(line -> line != null)
                .map(line -> line.toLowerCase(Locale.ROOT))
                .anyMatch(line -> line.contains("claimed") && line.contains("today"));
        if (alreadyExplained) {
            return result;
        }

        String notice = manager.getMessage("already-claimed-today");
        if (notice == null || notice.isBlank()) {
            notice = "&#FF5555 You already claimed a reward today. Come back tomorrow!";
        }
        int insertAt = result.size();
        for (int i = 0; i < result.size(); i++) {
            String line = result.get(i);
            if (line != null && line.toLowerCase(Locale.ROOT).contains("click to claim")) {
                insertAt = i;
                break;
            }
        }
        result.add(insertAt, notice);
        return result;
    }

    /** Builds one reward item that is given to the player on claim. */
    public ItemStack buildRewardItem(ItemDef def, Player player, Integer day) {
        String resolvedName = manager.resolve(player, def.displayName(), day);
        List<String> resolvedLore = manager.resolve(player, def.lore(), day);
        ItemStack item = buildItem(def.material(), resolvedName, resolvedLore, def.glint(),
                def.attributes(), def.headTextureId(), def.headTexture(), "reward_item");
        item.setAmount(Math.max(1, def.amount()));
        return item;
    }

    private ItemStack buildItem(Material material, String displayName, List<String> lore, boolean glint,
                                List<String> attributes, String textureId, String directTexture, String keyPrefix) {
        boolean hasTexture = (textureId != null && !textureId.isBlank())
                || (directTexture != null && !directTexture.isBlank());
        Material effective = hasTexture ? Material.PLAYER_HEAD : material;
        ItemStack item = new ItemStack(effective);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        if (displayName != null) {
            meta.displayName(noItalic(displayName));
        }
        if (lore != null && !lore.isEmpty()) {
            List<Component> lines = new ArrayList<>(lore.size());
            for (String line : lore) {
                lines.add(noItalic(line));
            }
            meta.lore(lines);
        }
        meta.setEnchantmentGlintOverride(glint);
        applyAttributes(meta, attributes, keyPrefix);
        if (meta instanceof SkullMeta skull) {
            applyHeadTexture(skull, textureId, directTexture);
        }
        item.setItemMeta(meta);
        return item;
    }

    /** Deserializes legacy text and forces non-italic (item names/lore are italic by default). */
    private Component noItalic(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text)
                .decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private void applyHeadTexture(SkullMeta meta, String textureId, String directTexture) {
        String value = directTexture;
        String owner = null;
        if (textureId != null && !textureId.isBlank()) {
            TextureDef texture = manager.getTexture(textureId);
            if (texture != null) {
                value = texture.value();
                owner = texture.owner();
            }
        }
        if (value != null && !value.isBlank()) {
            // Base64 texture value or texture URL -> skin URL (non-blocking).
            String skinUrl = resolveSkinUrl(value.trim());
            if (skinUrl == null) {
                plugin.getLogger().warning("Could not resolve a skin URL from head texture value '" + value.trim() + "'.");
                return;
            }
            PlayerProfile profile = Bukkit.createPlayerProfile(UUID.randomUUID(), "AdventHead");
            try {
                profile.getTextures().setSkin(new URL(skinUrl));
            } catch (MalformedURLException e) {
                plugin.getLogger().warning("Invalid skin URL '" + skinUrl + "'.");
                return;
            }
            meta.setOwnerProfile(profile);
        } else if (owner != null && !owner.isBlank()) {
            // Minecraft account name (e.g. MHF_Present1), resolved async by the server.
            PlayerProfile profile = Bukkit.createPlayerProfile(owner.trim());
            meta.setOwnerProfile(profile);
        }
    }

    /**
     * Accepts either a textures.minecraft.net URL or a base64 texture value
     * and returns the skin URL.
     */
    private String resolveSkinUrl(String value) {
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return value;
        }
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            int urlKey = json.indexOf("\"url\"");
            if (urlKey < 0) {
                return null;
            }
            int colon = json.indexOf(':', urlKey);
            int firstQuote = json.indexOf('"', colon);
            int secondQuote = json.indexOf('"', firstQuote + 1);
            if (firstQuote < 0 || secondQuote < 0) {
                return null;
            }
            return json.substring(firstQuote + 1, secondQuote);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void applyAttributes(ItemMeta meta, List<String> attributes, String keyPrefix) {
        if (attributes == null || attributes.isEmpty()) {
            return;
        }
        int index = 0;
        for (String raw : attributes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] parts = raw.split(":");
            if (parts.length < 3) {
                plugin.getLogger().warning("Invalid attribute '" + raw + "' (expected key:amount:operation:slot).");
                continue;
            }
            Attribute attribute = resolveAttribute(parts[0].trim());
            if (attribute == null) {
                plugin.getLogger().warning("Unknown attribute '" + parts[0].trim() + "'.");
                continue;
            }
            double amount;
            try {
                amount = Double.parseDouble(parts[1].trim());
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("Invalid attribute amount in '" + raw + "'.");
                continue;
            }
            AttributeModifier.Operation operation = parseOperation(parts[2].trim());
            EquipmentSlotGroup slot = parts.length >= 4 ? parseSlot(parts[3].trim()) : EquipmentSlotGroup.HAND;
            String keyName = (keyPrefix + "_" + index).toLowerCase().replaceAll("[^a-z0-9._-]", "_");
            NamespacedKey key = new NamespacedKey(plugin, keyName);
            meta.addAttributeModifier(attribute, new AttributeModifier(key, amount, operation, slot));
            index++;
        }
    }

    private Attribute resolveAttribute(String name) {
        try {
            String normalized = name.trim().toLowerCase();
            if (normalized.startsWith("generic_")) {
                normalized = normalized.substring("generic_".length());
            }
            if (normalized.startsWith("player_")) {
                normalized = normalized.substring("player_".length());
            }
            if (normalized.startsWith("zombie_")) {
                normalized = normalized.substring("zombie_".length());
            }
            Attribute attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(normalized));
            if (attribute != null) {
                return attribute;
            }
            return Registry.ATTRIBUTE.get(NamespacedKey.minecraft(name.trim().toLowerCase()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private AttributeModifier.Operation parseOperation(String name) {
        try {
            return AttributeModifier.Operation.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Unknown attribute operation '" + name + "', using ADD_NUMBER.");
            return AttributeModifier.Operation.ADD_NUMBER;
        }
    }

    private EquipmentSlotGroup parseSlot(String name) {
        EquipmentSlotGroup slot = EquipmentSlotGroup.getByName(name.trim().toLowerCase());
        if (slot == null) {
            plugin.getLogger().warning("Unknown equipment slot '" + name + "', using HAND.");
            return EquipmentSlotGroup.HAND;
        }
        return slot;
    }
}
