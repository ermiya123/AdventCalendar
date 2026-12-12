package com.adventcalendar.gui;

import com.adventcalendar.AdventCalendarPlugin;
import com.adventcalendar.manager.AdventManager;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * The 24-door advent menu. Clicks are handled on the player's
 * region thread (Folia-safe) and the menu refreshes in place.
 */
public class AdventMenu implements Listener {

    private static final int[] DOOR_SLOTS_54 = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final AdventCalendarPlugin plugin;
    private final AdventManager manager;

    public AdventMenu(AdventCalendarPlugin plugin, AdventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /** Marker holder so we can recognize our own inventories. */
    public static class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public void open(Player player) {
        int size = manager.getMenuSize();
        String title = manager.resolve(player, manager.getMenuTitle(), null);
        Inventory inventory = Bukkit.createInventory(new Holder(), size,
                LegacyComponentSerializer.legacySection().deserialize(title));

        ItemStack filler = manager.buildFiller();
        for (int i = 0; i < size; i++) {
            inventory.setItem(i, filler);
        }
        int[] slots = doorSlots(size);
        for (int day = 1; day <= 24; day++) {
            inventory.setItem(slots[day - 1], manager.buildDoorItem(player, day));
        }
        inventory.setItem(infoSlot(size), manager.buildInfoItem(player));

        player.openInventory(inventory);
        manager.playSound(player, "open");
        if (manager.isAllClaimed(player)) {
            manager.sendMessage(player, "finished", null);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) {
            return;
        }
        int day = dayForSlot(rawSlot, top.getSize());
        if (day <= 0) {
            return;
        }
        manager.tryClaim(player, day);
        refresh(player, top);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!manager.isAutoOpenOnJoin()) {
            return;
        }
        Player player = event.getPlayer();
        // Folia: run on the player's own region thread.
        player.getScheduler().run(plugin, task -> open(player), null);
    }

    private void refresh(Player player, Inventory inventory) {
        int size = inventory.getSize();
        int[] slots = doorSlots(size);
        for (int day = 1; day <= 24; day++) {
            inventory.setItem(slots[day - 1], manager.buildDoorItem(player, day));
        }
        inventory.setItem(infoSlot(size), manager.buildInfoItem(player));
    }

    private int[] doorSlots(int size) {
        if (size >= 54) {
            return DOOR_SLOTS_54;
        }
        int[] slots = new int[24];
        for (int i = 0; i < 24 && i < size; i++) {
            slots[i] = i;
        }
        return slots;
    }

    private int infoSlot(int size) {
        return size >= 54 ? 49 : size - 1;
    }

    private int dayForSlot(int rawSlot, int size) {
        int[] slots = doorSlots(size);
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == rawSlot) {
                return i + 1;
            }
        }
        return -1;
    }
}
