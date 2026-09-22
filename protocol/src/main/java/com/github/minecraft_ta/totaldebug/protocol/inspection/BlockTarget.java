package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;
import java.util.UUID;

/** A position in the current game session; refresh follows that position, not a retained object. */
public record BlockTarget(String sessionId, String dimension, int x, int y, int z, Face face) {
    public enum Face {
        UNSIDED,
        DOWN,
        UP,
        NORTH,
        SOUTH,
        WEST,
        EAST
    }

    public BlockTarget {
        UUID.fromString(sessionId);
        if (dimension == null
                || dimension.length() > 256
                || !dimension.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")
                || Math.abs((long) x) > 30_000_000
                || Math.abs((long) z) > 30_000_000
                || y < -4096
                || y > 4096) throw new IllegalArgumentException("Invalid block target");
        Objects.requireNonNull(face);
    }

    public BlockTarget withFace(Face next) {
        return new BlockTarget(sessionId, dimension, x, y, z, next);
    }
}
