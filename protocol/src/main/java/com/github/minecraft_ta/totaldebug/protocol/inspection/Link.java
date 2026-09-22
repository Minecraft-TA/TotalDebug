package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;

/** A labeled reference to another subject or to code. Exactly one target is present. */
public record Link(String label, SubjectRef subject, CodeRef code) {
    public Link {
        label = Objects.requireNonNullElse(label, "");
        if ((subject == null) == (code == null)) {
            throw new IllegalArgumentException("A link targets exactly one subject or code reference");
        }
    }

    public static Link to(String label, SubjectRef subject) {
        return new Link(label, Objects.requireNonNull(subject, "subject"), null);
    }

    public static Link code(String label, CodeRef code) {
        return new Link(label, null, Objects.requireNonNull(code, "code"));
    }
}
