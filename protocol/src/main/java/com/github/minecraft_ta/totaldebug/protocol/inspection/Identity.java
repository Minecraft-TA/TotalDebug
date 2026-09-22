package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.List;
import java.util.Objects;

/**
 * The inspection header. {@code code} lists the runtime classes that implement the subject, most specific first.
 */
public record Identity(String title, String typeId, String location, List<Link> code) {
    public Identity {
        title = Objects.requireNonNull(title, "title");
        typeId = Objects.requireNonNullElse(typeId, "");
        location = Objects.requireNonNullElse(location, "");
        code = List.copyOf(Objects.requireNonNullElse(code, List.of()));
        for (Link link : code) {
            if (link.code() == null) {
                throw new IllegalArgumentException("Identity code links must target code");
            }
        }
    }
}
