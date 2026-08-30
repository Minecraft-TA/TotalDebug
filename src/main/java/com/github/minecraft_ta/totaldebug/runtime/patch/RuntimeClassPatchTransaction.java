package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record RuntimeClassPatchTransaction(
        UUID id,
        RuntimeClassId classId,
        String beforeSha256,
        String afterSha256,
        long beforeRevision,
        long afterRevision,
        byte[] beforeBytecode,
        byte[] afterBytecode,
        Instant createdAt,
        State state
) {
    public RuntimeClassPatchTransaction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(classId, "classId");
        Objects.requireNonNull(beforeSha256, "beforeSha256");
        Objects.requireNonNull(afterSha256, "afterSha256");
        if (beforeRevision < 1 || afterRevision <= beforeRevision) {
            throw new IllegalArgumentException("Transaction revisions must increase");
        }
        beforeBytecode = Objects.requireNonNull(beforeBytecode, "beforeBytecode").clone();
        afterBytecode = Objects.requireNonNull(afterBytecode, "afterBytecode").clone();
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(state, "state");
    }

    @Override
    public byte[] beforeBytecode() {
        return this.beforeBytecode.clone();
    }

    @Override
    public byte[] afterBytecode() {
        return this.afterBytecode.clone();
    }

    public enum State {
        APPLIED,
        ROLLED_BACK,
        SUPERSEDED
    }
}
