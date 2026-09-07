package com.github.minecraft_ta.totaldebug.protocol.behavior;

import java.util.Objects;
import java.util.UUID;

public record DebugBehaviorResult(UUID requestId, boolean success, String message, String runtimeIdentity,
                                  UUID worldSessionId) {
    public DebugBehaviorResult {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(runtimeIdentity, "runtimeIdentity");
        if (success) Objects.requireNonNull(worldSessionId, "worldSessionId");
        if (message.length() > 16_384 || runtimeIdentity.length() > 1024) {
            throw new IllegalArgumentException("Behavior result exceeds the text limit");
        }
    }
}
