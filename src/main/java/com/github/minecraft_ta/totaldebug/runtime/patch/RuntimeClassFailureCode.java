package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.util.Arrays;

/** Stable failure codes shared by the runtime class service and its wire protocol. */
public enum RuntimeClassFailureCode {
    NONE(0),
    NOT_LOADED(1),
    AMBIGUOUS_CLASSLOADER(2),
    UNMODIFIABLE(3),
    AGENT_UNAVAILABLE(4),
    STALE_REVISION_OR_HASH(5),
    EXTERNAL_MODIFICATION(6),
    INTERNAL_FAILURE(7),
    INVALID_REQUEST(8),
    INCOMPATIBLE_SCHEMA(9),
    TRANSACTION_CONFLICT(10),
    BUSY(11),
    DEADLINE_EXCEEDED(12),
    SESSION_EXPIRED(13);

    private final byte wireId;

    RuntimeClassFailureCode(int wireId) {
        this.wireId = (byte) wireId;
    }

    public byte wireId() {
        return this.wireId;
    }

    public static RuntimeClassFailureCode fromWireId(byte wireId) {
        return Arrays.stream(values())
                .filter(value -> value.wireId == wireId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown runtime class failure code " + wireId));
    }
}
