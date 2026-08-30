package com.github.minecraft_ta.totaldebug.runtime.agent;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

public final class EmbeddedRuntimeAgent {
    public static final String RESOURCE_PATH = "META-INF/totaldebug/agent/totaldebug-agent.jar";
    public static final int MAX_SIZE_BYTES = 1024 * 1024;

    private final byte[] jarBytes;
    private final String sha256;

    private EmbeddedRuntimeAgent(byte[] jarBytes) {
        this.jarBytes = jarBytes.clone();
        this.sha256 = sha256(this.jarBytes);
    }

    public static EmbeddedRuntimeAgent load() throws IOException {
        ClassLoader classLoader = EmbeddedRuntimeAgent.class.getClassLoader();
        if (classLoader == null) {
            throw new IllegalStateException("TotalDebug runtime agent resource has no owning classloader");
        }
        return load(classLoader, RESOURCE_PATH, MAX_SIZE_BYTES);
    }

    static EmbeddedRuntimeAgent load(ClassLoader classLoader, String resourcePath, int maximumSize) throws IOException {
        Objects.requireNonNull(classLoader, "classLoader");
        Objects.requireNonNull(resourcePath, "resourcePath");
        if (maximumSize <= 0) {
            throw new IllegalArgumentException("maximumSize must be positive");
        }

        try (InputStream input = classLoader.getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IOException("Missing embedded TotalDebug runtime agent resource " + resourcePath);
            }
            byte[] bytes = input.readNBytes(maximumSize + 1);
            if (bytes.length > maximumSize) {
                throw new IOException(
                        "Embedded TotalDebug runtime agent exceeds the " + maximumSize + " byte limit"
                );
            }
            if (bytes.length == 0) {
                throw new IOException("Embedded TotalDebug runtime agent is empty");
            }
            return new EmbeddedRuntimeAgent(bytes);
        }
    }

    static EmbeddedRuntimeAgent fromBytes(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length == 0) {
            throw new IllegalArgumentException("bytes must not be empty");
        }
        if (bytes.length > MAX_SIZE_BYTES) {
            throw new IllegalArgumentException("bytes exceed the embedded runtime agent size limit");
        }
        return new EmbeddedRuntimeAgent(bytes);
    }

    public byte[] jarBytes() {
        return this.jarBytes.clone();
    }

    public int size() {
        return this.jarBytes.length;
    }

    public String sha256() {
        return this.sha256;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
