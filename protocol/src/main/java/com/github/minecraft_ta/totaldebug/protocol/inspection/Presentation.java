package com.github.minecraft_ta.totaldebug.protocol.inspection;

/** A rendering hint for an aspect. Viewers render unknown or absent hints as {@link #FACTS}. */
public enum Presentation {
    FACTS,
    SLOTS,
    FACES,
    COMPONENTS,
    CONNECTIONS
}
