package com.github.minecraft_ta.totaldebug.agentbootstrap;

import java.lang.instrument.Instrumentation;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public final class AgentAccess {
    public static final int PROTOCOL_VERSION = 1;

    private static final AtomicReference<Installation> INSTALLATION = new AtomicReference<>();

    private AgentAccess() {
    }

    static void install(Instrumentation instrumentation, String arguments) {
        Objects.requireNonNull(instrumentation, "instrumentation");
        ParsedArguments parsedArguments = ParsedArguments.parse(arguments);
        Installation candidate = new Installation(
                instrumentation,
                parsedArguments.protocolVersion,
                parsedArguments.artifactSha256
        );

        while (true) {
            Installation current = INSTALLATION.get();
            if (current == null) {
                if (INSTALLATION.compareAndSet(null, candidate)) {
                    return;
                }
                continue;
            }
            if (current.matches(candidate)) {
                return;
            }
            throw new IllegalStateException("TotalDebug runtime agent is already installed with different state");
        }
    }

    public static Instrumentation instrumentation() {
        Installation installation = INSTALLATION.get();
        return installation == null ? null : installation.instrumentation;
    }

    public static int protocolVersion() {
        Installation installation = INSTALLATION.get();
        return installation == null ? PROTOCOL_VERSION : installation.protocolVersion;
    }

    public static String artifactSha256() {
        Installation installation = INSTALLATION.get();
        return installation == null ? "" : installation.artifactSha256;
    }

    private static final class Installation {
        private final Instrumentation instrumentation;
        private final int protocolVersion;
        private final String artifactSha256;

        private Installation(Instrumentation instrumentation, int protocolVersion, String artifactSha256) {
            this.instrumentation = instrumentation;
            this.protocolVersion = protocolVersion;
            this.artifactSha256 = artifactSha256;
        }

        private boolean matches(Installation other) {
            return this.instrumentation == other.instrumentation
                    && this.protocolVersion == other.protocolVersion
                    && this.artifactSha256.equals(other.artifactSha256);
        }
    }

    private static final class ParsedArguments {
        private final int protocolVersion;
        private final String artifactSha256;

        private ParsedArguments(int protocolVersion, String artifactSha256) {
            this.protocolVersion = protocolVersion;
            this.artifactSha256 = artifactSha256;
        }

        private static ParsedArguments parse(String arguments) {
            if (arguments == null || arguments.isBlank()) {
                return new ParsedArguments(PROTOCOL_VERSION, "");
            }

            Integer protocolVersion = null;
            String artifactSha256 = null;
            for (String argument : arguments.split(";", -1)) {
                int separator = argument.indexOf('=');
                if (separator <= 0 || separator == argument.length() - 1) {
                    throw new IllegalArgumentException("Invalid TotalDebug agent argument: " + argument);
                }
                String name = argument.substring(0, separator);
                String value = argument.substring(separator + 1);
                switch (name) {
                    case "protocol" -> {
                        if (protocolVersion != null) {
                            throw new IllegalArgumentException("Duplicate TotalDebug agent protocol argument");
                        }
                        try {
                            protocolVersion = Integer.parseInt(value);
                        } catch (NumberFormatException exception) {
                            throw new IllegalArgumentException("Invalid TotalDebug agent protocol: " + value, exception);
                        }
                    }
                    case "sha256" -> {
                        if (artifactSha256 != null) {
                            throw new IllegalArgumentException("Duplicate TotalDebug agent sha256 argument");
                        }
                        artifactSha256 = normalizeSha256(value);
                    }
                    default -> throw new IllegalArgumentException("Unknown TotalDebug agent argument: " + name);
                }
            }

            if (protocolVersion == null || artifactSha256 == null) {
                throw new IllegalArgumentException("TotalDebug agent arguments require protocol and sha256");
            }
            if (protocolVersion != PROTOCOL_VERSION) {
                throw new IllegalArgumentException(
                        "Unsupported TotalDebug agent protocol " + protocolVersion + ", expected " + PROTOCOL_VERSION
                );
            }
            return new ParsedArguments(protocolVersion, artifactSha256);
        }

        private static String normalizeSha256(String value) {
            String normalized = value.toLowerCase(Locale.ROOT);
            if (normalized.length() != 64) {
                throw new IllegalArgumentException("TotalDebug agent sha256 must contain 64 hexadecimal characters");
            }
            for (int index = 0; index < normalized.length(); index++) {
                char character = normalized.charAt(index);
                if ((character < '0' || character > '9') && (character < 'a' || character > 'f')) {
                    throw new IllegalArgumentException("TotalDebug agent sha256 must contain 64 hexadecimal characters");
                }
            }
            return normalized;
        }
    }
}
