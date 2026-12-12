package com.adventcalendar;

import com.adventcalendar.command.AdventCommand;
import com.adventcalendar.data.ClaimStore;
import com.adventcalendar.gui.AdventMenu;
import com.adventcalendar.manager.AdventManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * AdventCalendar — a fully config-driven Advent Calendar plugin for Folia 1.21.11.
 *
 * <p>PlugMan compatible: all state lives in instance fields (no static leaks),
 * open menus are closed and data is saved in {@link #onDisable()}, and only
 * Folia schedulers are used (no Bukkit scheduler).</p>
 */
public class AdventCalendarPlugin extends JavaPlugin {

    private AdventManager manager;
    private ClaimStore claimStore;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.claimStore = new ClaimStore(this);
        this.manager = new AdventManager(this);
        this.manager.reload();

        AdventMenu menu = new AdventMenu(this, manager);
        getServer().getPluginManager().registerEvents(menu, this);

        PluginCommand command = getCommand("advent");
        if (command != null) {
            AdventCommand executor = new AdventCommand(this, manager, menu);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        getLogger().info("AdventCalendar enabled. Calendar starts on " + manager.getStartDate() + ".");
    }

    @Override
    public void onDisable() {
        // PlugMan-safe shutdown: close our menus, persist data, drop references.
        try {
            for (Player player : Bukkit.getOnlinePlayers()) {
                Inventory top = player.getOpenInventory().getTopInventory();
                if (top != null && top.getHolder() instanceof AdventMenu.Holder) {
                    player.closeInventory();
                }
            }
        } catch (Exception ignored) {
            // Server is shutting down; nothing more we can do here.
        }
        if (claimStore != null) {
            claimStore.save();
        }
        manager = null;
        claimStore = null;
    }

    public AdventManager getManager() {
        return manager;
    }

    public ClaimStore getClaimStore() {
        return claimStore;
    }
}
