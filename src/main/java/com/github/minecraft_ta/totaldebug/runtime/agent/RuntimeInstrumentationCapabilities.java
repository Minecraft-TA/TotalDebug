package com.github.minecraft_ta.totaldebug.runtime.agent;

import java.lang.instrument.Instrumentation;
import java.util.Objects;

public record RuntimeInstrumentationCapabilities(
        Instrumentation instrumentation,
        int protocolVersion,
        String artifactSha256,
        boolean redefineClasses,
        boolean retransformClasses
) {
    public RuntimeInstrumentationCapabilities {
        Objects.requireNonNull(instrumentation, "instrumentation");
        Objects.requireNonNull(artifactSha256, "artifactSha256");
    }
}
