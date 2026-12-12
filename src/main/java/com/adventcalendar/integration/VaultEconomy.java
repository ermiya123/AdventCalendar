package com.adventcalendar.integration;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.math.BigDecimal;

/** Optional Vault economy bridge using reflection, so Vault is not a hard dependency. */
public final class VaultEconomy {

    private static final String ECONOMY_CLASS = "net.milkbowl.vault.economy.Economy";
    private volatile Plugin cachedVault;
    private volatile Class<?> cachedEconomyClass;

    public boolean isAvailable() {
        return resolveProvider() != null;
    }

    /** Deposits money to the player; returns false if no provider or the transaction failed. */
    public boolean deposit(Player player, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            return true;
        }
        double numericAmount = amount.doubleValue();
        if (!Double.isFinite(numericAmount)) {
            return false;
        }

        EconomyProvider provider = resolveProvider();
        if (provider == null) {
            return false;
        }
        try {
            Method deposit = provider.economyClass().getMethod("depositPlayer", OfflinePlayer.class, double.class);
            Object response = deposit.invoke(provider.economy(), player, numericAmount);
            if (response == null) {
                return false;
            }
            Method success = response.getClass().getMethod("transactionSuccess");
            return Boolean.TRUE.equals(success.invoke(response));
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    private EconomyProvider resolveProvider() {
        Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
        if (vault == null || !vault.isEnabled()) {
            return null;
        }

        Class<?> economyClass = loadEconomyClass(vault);
        if (economyClass == null) {
            return null;
        }
        try {
            @SuppressWarnings({"rawtypes", "unchecked"})
            RegisteredServiceProvider<?> registration = Bukkit.getServicesManager()
                    .getRegistration((Class) economyClass);
            if (registration == null || registration.getProvider() == null) {
                return null;
            }
            return new EconomyProvider(economyClass, registration.getProvider());
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private synchronized Class<?> loadEconomyClass(Plugin vault) {
        if (cachedVault == vault) {
            return cachedEconomyClass;
        }
        cachedVault = vault;
        cachedEconomyClass = null;
        try {
            cachedEconomyClass = Class.forName(ECONOMY_CLASS, false, vault.getClass().getClassLoader());
        } catch (ClassNotFoundException | LinkageError ignored) {
            // Vault is present but its API is not accessible; treat the integration as unavailable.
        }
        return cachedEconomyClass;
    }

    private record EconomyProvider(Class<?> economyClass, Object economy) {
    }
}
