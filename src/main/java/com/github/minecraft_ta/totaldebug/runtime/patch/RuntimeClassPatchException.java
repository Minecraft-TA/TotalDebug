package com.github.minecraft_ta.totaldebug.runtime.patch;

public final class RuntimeClassPatchException extends RuntimeException {
    public RuntimeClassPatchException(String message) {
        super(message);
    }

    public RuntimeClassPatchException(String message, Throwable cause) {
        super(message, cause);
    }
}
