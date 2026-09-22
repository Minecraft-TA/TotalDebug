package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;

/** A statement about the inspection itself, such as a skipped neighbor or a client copy. */
public record Notice(Severity severity, String text) {
    public Notice {
        Objects.requireNonNull(severity, "severity");
        text = Objects.requireNonNull(text, "text");
    }

    public static Notice info(String text) {
        return new Notice(Severity.INFO, text);
    }

    public static Notice warning(String text) {
        return new Notice(Severity.WARNING, text);
    }

    public enum Severity {
        INFO,
        WARNING
    }
}
