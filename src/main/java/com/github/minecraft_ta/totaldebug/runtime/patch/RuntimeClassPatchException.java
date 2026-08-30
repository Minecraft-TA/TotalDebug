package com.github.minecraft_ta.totaldebug.runtime.patch;

public final class RuntimeClassPatchException extends RuntimeException {
    private final RuntimeClassFailureCode code;

    public RuntimeClassPatchException(String message) {
        this(RuntimeClassFailureCode.INTERNAL_FAILURE, message);
    }

    public RuntimeClassPatchException(String message, Throwable cause) {
        this(RuntimeClassFailureCode.INTERNAL_FAILURE, message, cause);
    }

    public RuntimeClassPatchException(RuntimeClassFailureCode code, String message) {
        super(message);
        this.code = java.util.Objects.requireNonNull(code, "code");
    }

    public RuntimeClassPatchException(RuntimeClassFailureCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = java.util.Objects.requireNonNull(code, "code");
    }

    public RuntimeClassFailureCode code() {
        return this.code;
    }
}
