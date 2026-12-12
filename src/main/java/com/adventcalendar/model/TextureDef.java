package com.adventcalendar.model;

/**
 * A named head texture. Either a base64 texture {@code value}
 * or a Minecraft account {@code owner} (e.g. MHF_Present1).
 */
public record TextureDef(String value, String owner) {
}
