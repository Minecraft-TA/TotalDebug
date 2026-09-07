package com.github.minecraft_ta.totaldebug.protocol.behavior;

import java.util.Objects;
import java.util.UUID;

/** A complete source definition and the compiled bundle for one server runtime. */
public record DebugBehaviorDefinition(UUID id, String name, Kind kind, String source,
                                      String entryClass, String classBundle, String runtimeIdentity) {
    public enum Kind { ITEM, BLOCK }

    public DebugBehaviorDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        requireText(name, "name", 256);
        requireText(source, "source", DebugBehaviorCodec.MAX_REQUEST_BYTES);
        requireText(entryClass, "entryClass", 1024);
        requireText(classBundle, "classBundle", DebugBehaviorCodec.MAX_REQUEST_BYTES);
        requireText(runtimeIdentity, "runtimeIdentity", 1024);
    }

    static void requireText(String value, String field, int limit) {
        Objects.requireNonNull(value, field);
        if (value.isBlank() || value.length() > limit) {
            throw new IllegalArgumentException("Behavior " + field + " must contain 1 to " + limit + " characters");
        }
    }
}
