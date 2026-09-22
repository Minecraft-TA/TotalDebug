package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.UUID;

public record InspectionResult(
        String id, BlockInspection capture, String error, InspectionAppearance appearance) {
    public InspectionResult {
        UUID.fromString(id);
        BlockInspection.text(error);
        if ((capture == null) == error.isEmpty())
            throw new IllegalArgumentException("Result needs a capture or an error");
    }

    public InspectionResult(String id, BlockInspection capture, String error) {
        this(id, capture, error, null);
    }

    public static InspectionResult failed(String id, String error) {
        return new InspectionResult(id, null, error);
    }
}
