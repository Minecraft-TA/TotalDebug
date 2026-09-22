package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Objects;

/** The answer to one inspection request. Only {@link Status#OK} carries an inspection. */
public record InspectionResult(Status status, String message, Inspection inspection) {
    public InspectionResult {
        Objects.requireNonNull(status, "status");
        message = Objects.requireNonNullElse(message, "");
        if ((status == Status.OK) != (inspection != null)) {
            throw new IllegalArgumentException("Only a successful result carries an inspection");
        }
    }

    public static InspectionResult ok(Inspection inspection) {
        return new InspectionResult(Status.OK, "", Objects.requireNonNull(inspection, "inspection"));
    }

    public static InspectionResult of(Status status, String message) {
        if (status == Status.OK) {
            throw new IllegalArgumentException("A successful result needs an inspection");
        }
        return new InspectionResult(status, message, null);
    }

    public enum Status {
        OK,
        /** The server's inspection policy refused the request. */
        DENIED,
        /** The subject cannot be inspected now, for example because its chunk is not loaded. */
        UNAVAILABLE,
        /** Too many inspections are pending; retry later. */
        BUSY,
        FAILED
    }
}
