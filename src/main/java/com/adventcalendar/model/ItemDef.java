package com.adventcalendar.model;

import org.bukkit.Material;

import java.util.List;

/**
 * One item that is given to the player when a day is claimed.
 * Also reused for the menu info item.
 */
public record ItemDef(Material material, int amount, String displayName, List<String> lore,
                      boolean glint, String headTextureId, String headTexture, List<String> attributes) {
}
