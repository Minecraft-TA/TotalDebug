package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;

/** When and where an inspection was built. */
public record Capture(Side side, Authority authority, String dimension, long gameTime, long wallTimeMillis,
                      int buildMicros) {
    public Capture {
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(authority, "authority");
        dimension = Objects.requireNonNullElse(dimension, "");
        if (buildMicros < 0) {
            throw new IllegalArgumentException("buildMicros must not be negative");
        }
    }

    public enum Side {
        SERVER,
        CLIENT
    }

    public enum Authority {
        /** Read from the logical server that owns the state. */
        AUTHORITATIVE,
        /** Read from what the client has been sent; it may be incomplete or stale. */
        CLIENT_COPY
    }
}
