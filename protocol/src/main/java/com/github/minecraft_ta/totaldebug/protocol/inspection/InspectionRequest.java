package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;
import java.util.UUID;

public record InspectionRequest(String id, BlockTarget target) {
    public InspectionRequest {
        UUID.fromString(id);
        Objects.requireNonNull(target);
    }
}
