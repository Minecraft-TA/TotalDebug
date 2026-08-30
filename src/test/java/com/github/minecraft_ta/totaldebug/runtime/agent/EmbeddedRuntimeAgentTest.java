package com.github.minecraft_ta.totaldebug.runtime.agent;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmbeddedRuntimeAgentTest {
    @Test
    void loadsTheGeneratedResourceAndReturnsDefensiveBytes() throws Exception {
        EmbeddedRuntimeAgent embeddedAgent = EmbeddedRuntimeAgent.load();
        byte[] firstRead = embeddedAgent.jarBytes();
        byte[] original = firstRead.clone();

        firstRead[0] ^= 0x7f;

        assertArrayEquals(original, embeddedAgent.jarBytes());
        assertNotEquals(firstRead[0], embeddedAgent.jarBytes()[0]);
        assertEquals(original.length, embeddedAgent.size());
        assertEquals(
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original)),
                embeddedAgent.sha256()
        );
    }

    @Test
    void rejectsAResourceLargerThanTheConfiguredLimit() {
        byte[] bytes = new byte[9];
        ClassLoader classLoader = resourceClassLoader(bytes);

        IOException exception = assertThrows(
                IOException.class,
                () -> EmbeddedRuntimeAgent.load(classLoader, "agent.jar", 8)
        );

        assertEquals("Embedded TotalDebug runtime agent exceeds the 8 byte limit", exception.getMessage());
    }

    @Test
    void rejectsAMissingResource() {
        ClassLoader classLoader = resourceClassLoader(null);

        IOException exception = assertThrows(
                IOException.class,
                () -> EmbeddedRuntimeAgent.load(classLoader, "missing.jar", 8)
        );

        assertEquals("Missing embedded TotalDebug runtime agent resource missing.jar", exception.getMessage());
    }

    private static ClassLoader resourceClassLoader(byte[] bytes) {
        return new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                return bytes == null ? null : new ByteArrayInputStream(bytes);
            }
        };
    }
}
