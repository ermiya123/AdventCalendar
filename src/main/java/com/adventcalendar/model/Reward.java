package com.adventcalendar.model;

import org.bukkit.Material;

import java.math.BigDecimal;
import java.util.List;

/**
 * A single advent day (1-24) with its door appearance for every state,
 * the items it gives, the commands it runs and its claim message.
 */
public record Reward(int day, String displayName, List<String> lore, Material material,
                     String headTextureId, String headTexture, boolean glint, List<String> attributes,
                     String lockedDisplayName, List<String> lockedLore, String lockedHeadTextureId, String lockedHeadTexture,
                     String claimedDisplayName, List<String> claimedLore, String claimedHeadTextureId, String claimedHeadTexture,
                     String message, List<String> commands, List<ItemDef> items,
                     List<SlimefunItemDef> slimefunItems, BigDecimal money) {
}
