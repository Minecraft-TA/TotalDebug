package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.List;
import java.util.Objects;

/** What the subject is doing or waiting for, with ordered supporting statements. */
public record Diagnosis(State state, String headline, List<Statement> statements) {
    public Diagnosis {
        Objects.requireNonNull(state, "state");
        headline = Objects.requireNonNull(headline, "headline");
        statements = List.copyOf(Objects.requireNonNullElse(statements, List.of()));
    }

    public enum State {
        WORKING,
        WAITING,
        BLOCKED,
        IDLE,
        UNKNOWN
    }
}
