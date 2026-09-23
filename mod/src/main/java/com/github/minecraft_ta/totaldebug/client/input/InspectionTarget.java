package com.github.minecraft_ta.totaldebug.client.input;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.Objects;

/** What the player asked to inspect, and the part they pointed at, such as the block side that was hit. */
public record InspectionTarget(SubjectRef subject, String focus) {
    public InspectionTarget {
        Objects.requireNonNull(subject, "subject");
        focus = Objects.requireNonNullElse(focus, "");
    }

    public static InspectionTarget of(SubjectRef subject) {
        return new InspectionTarget(subject, "");
    }
}
