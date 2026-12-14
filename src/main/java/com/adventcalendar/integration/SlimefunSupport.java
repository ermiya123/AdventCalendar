package com.adventcalendar.integration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Optional Slimefun bridge which deliberately uses reflection so the plugin can
 * still load when Slimefun is not installed and does not bundle Slimefun classes.
 */
public final class SlimefunSupport {

    private static final String ITEM_CLASS = "io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private volatile Plugin cachedPlugin;
    private volatile Method getByIdMethod;
    private volatile Method getItemMethod;
    private volatile Method getItemNameMethod;
    private volatile boolean apiUnavailable;

    public boolean isAvailable() {
        Plugin slimefun = Bukkit.getPluginManager().getPlugin("Slimefun");
        return slimefun != null && slimefun.isEnabled() && loadApi(slimefun);
    }

    /** Returns a copy of the registered Slimefun item with the requested stack size. */
    public ItemStack createItem(String id, int amount) {
        ItemInfo itemInfo = lookup(id);
        if (itemInfo == null) {
            return null;
        }
        ItemStack item = itemInfo.item().clone();
        item.setAmount(Math.max(1, amount));
        makeNonItalic(item);
        return item;
    }

    /**
     * Returns the configured item's display name in legacy section-color format.
     * If the Slimefun item is unavailable, a readable ID fallback is returned for GUI lore.
     */
    public String displayName(String id) {
        ItemInfo info = lookup(id);
        if (info != null) {
            return info.displayName();
        }
        return "&cUnknown Slimefun item: &f" + id;
    }

    private ItemInfo lookup(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        Plugin slimefun = Bukkit.getPluginManager().getPlugin("Slimefun");
        if (slimefun == null || !slimefun.isEnabled() || !loadApi(slimefun)) {
            return null;
        }

        try {
            Object slimefunItem = getByIdMethod.invoke(null, id.trim());
            if (slimefunItem == null) {
                slimefunItem = getByIdMethod.invoke(null, id.trim().toUpperCase(Locale.ROOT));
            }
            if (slimefunItem == null) {
                return null;
            }

            Object result = getItemMethod.invoke(slimefunItem);
            if (!(result instanceof ItemStack item)) {
                return null;
            }

            String displayName = readDisplayName(item);
            if (displayName == null || displayName.isBlank()) {
                Object itemName = getItemNameMethod.invoke(slimefunItem);
                if (itemName instanceof String text && !text.isBlank()) {
                    displayName = text;
                }
            }
            if (displayName == null || displayName.isBlank()) {
                displayName = humanize(item.getType());
            }
            return new ItemInfo(item.clone(), displayName);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    private void makeNonItalic(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        Component displayName = meta.displayName();
        if (displayName != null) {
            meta.displayName(displayName.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        }
        List<Component> lore = meta.lore();
        if (lore != null) {
            List<Component> nonItalicLore = new ArrayList<>(lore.size());
            for (Component line : lore) {
                String plain = ChatColor.stripColor(LEGACY.serialize(line));
                Component adjusted = plain != null && plain.trim().equalsIgnoreCase("Dynamic")
                        ? Component.empty() : line;
                nonItalicLore.add(adjusted.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            }
            meta.lore(nonItalicLore);
        }
        item.setItemMeta(meta);
    }

    private String readDisplayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        Component displayName = meta.displayName();
        return displayName == null ? null : LEGACY.serialize(
                displayName.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE));
    }

    private synchronized boolean loadApi(Plugin slimefun) {
        if (cachedPlugin == slimefun) {
            return !apiUnavailable;
        }
        cachedPlugin = slimefun;
        getByIdMethod = null;
        getItemMethod = null;
        getItemNameMethod = null;
        apiUnavailable = false;
        try {
            Class<?> itemClass = Class.forName(ITEM_CLASS, false, slimefun.getClass().getClassLoader());
            getByIdMethod = itemClass.getMethod("getById", String.class);
            getItemMethod = itemClass.getMethod("getItem");
            getItemNameMethod = itemClass.getMethod("getItemName");
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            apiUnavailable = true;
            return false;
        }
    }

    private String humanize(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    private record ItemInfo(ItemStack item, String displayName) {
    }
}
