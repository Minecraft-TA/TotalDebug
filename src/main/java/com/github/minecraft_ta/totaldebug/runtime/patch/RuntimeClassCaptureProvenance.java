package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.util.Arrays;

/** Describes how TotalDebug obtained the bytes in a managed runtime snapshot. */
public enum RuntimeClassCaptureProvenance {
    NONE(0),
    RETRANSFORMED_AT_JAVA_TRANSFORMER_TAIL(1),
    TOTALDEBUG_REDEFINED(2),
    TOTALDEBUG_ROLLED_BACK(3);

    private final byte wireId;

    RuntimeClassCaptureProvenance(int wireId) {
        this.wireId = (byte) wireId;
    }

    public byte wireId() {
        return this.wireId;
    }

    public static RuntimeClassCaptureProvenance fromWireId(byte wireId) {
        return Arrays.stream(values())
                .filter(value -> value.wireId == wireId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown runtime class provenance " + wireId));
    }
}
