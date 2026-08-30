package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.util.Objects;
import java.util.UUID;

public record RuntimeClassId(UUID value) {
    public RuntimeClassId {
        Objects.requireNonNull(value, "value");
    }

    static RuntimeClassId create() {
        return new RuntimeClassId(UUID.randomUUID());
    }
}
