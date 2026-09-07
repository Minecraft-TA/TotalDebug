package com.github.minecraft_ta.totaldebug.protocol.behavior;

import java.util.Objects;
import java.util.UUID;

/** Each operation uses its own correlation id. PREPARE requires no definition. */
public record DebugBehaviorRequest(UUID requestId, Action action, UUID definitionId,
                                   DebugBehaviorDefinition definition, UUID worldSessionId,
                                   String compilationInventoryId) {
    public enum Action { PREPARE, APPLY, BIND_HELD, BIND_TARGETED_BLOCK }

    public DebugBehaviorRequest {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(action, "action");
        if (action != Action.PREPARE) {
            Objects.requireNonNull(definitionId, "definitionId");
            Objects.requireNonNull(worldSessionId, "worldSessionId");
        } else if (worldSessionId != null) {
            throw new IllegalArgumentException("PREPARE must not carry a world session id");
        }
        if (action == Action.APPLY) {
            DebugBehaviorDefinition.requireText(compilationInventoryId, "compilationInventoryId", 1024);
            Objects.requireNonNull(definition, "definition");
            if (!definitionId.equals(definition.id())) {
                throw new IllegalArgumentException("Behavior definition id does not match the request");
            }
        } else if (definition != null || compilationInventoryId != null) {
            throw new IllegalArgumentException("Only APPLY may carry a behavior definition and compilation inventory id");
        }
    }
}
