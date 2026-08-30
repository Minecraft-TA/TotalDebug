package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.util.Objects;

public record RuntimeClassSnapshot(
        RuntimeClassDescriptor descriptor,
        byte[] bytecode,
        String sha256,
        long revision,
        RuntimeClassCaptureProvenance provenance
) {
    public RuntimeClassSnapshot {
        Objects.requireNonNull(descriptor, "descriptor");
        bytecode = Objects.requireNonNull(bytecode, "bytecode").clone();
        Objects.requireNonNull(sha256, "sha256");
        if (revision < 1) {
            throw new IllegalArgumentException("revision must be positive");
        }
        Objects.requireNonNull(provenance, "provenance");
    }

    @Override
    public byte[] bytecode() {
        return this.bytecode.clone();
    }
}
