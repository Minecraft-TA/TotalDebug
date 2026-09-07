package com.github.minecraft_ta.totaldebug.protocol.behavior;

import java.util.Objects;
import java.util.UUID;

/** Each operation uses its own correlation id. PREPARE requires no definition. */
public record DebugBehaviorRequest(UUID requestId, Action action, UUID definitionId,
                                   DebugBehaviorDefinition definition) {
    public enum Action { PREPARE, APPLY, BIND_HELD, BIND_TARGETED_BLOCK }

    public DebugBehaviorRequest {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(action, "action");
        if (action != Action.PREPARE) Objects.requireNonNull(definitionId, "definitionId");
        if (action == Action.APPLY) {
            Objects.requireNonNull(definition, "definition");
            if (!definitionId.equals(definition.id())) {
                throw new IllegalArgumentException("Behavior definition id does not match the request");
            }
        } else if (definition != null) {
            throw new IllegalArgumentException("Only APPLY may carry a behavior definition");
        }
    }
}
