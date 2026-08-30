package com.github.minecraft_ta.totaldebug.runtime.agent;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedAgentPackagingTest {
    private static final String BOOTSTRAP_PACKAGE =
            "com/github/minecraft_ta/totaldebug/agentbootstrap/";

    @Test
    void embeddedJarHasTheAgentManifestAndOnlyBootstrapClasses() throws Exception {
        EmbeddedRuntimeAgent embeddedAgent = EmbeddedRuntimeAgent.load();
        Set<String> entries = new HashSet<>();
        Manifest manifest;

        try (var input = new JarInputStream(new ByteArrayInputStream(embeddedAgent.jarBytes()))) {
            manifest = input.getManifest();
            JarEntry entry;
            while ((entry = input.getNextJarEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.add(entry.getName());
                }
            }
        }

        assertNotNull(manifest);
        Attributes attributes = manifest.getMainAttributes();
        assertEquals(
                "com.github.minecraft_ta.totaldebug.agentbootstrap.TotalDebugAgent",
                attributes.getValue("Premain-Class")
        );
        assertEquals(
                "com.github.minecraft_ta.totaldebug.agentbootstrap.TotalDebugAgent",
                attributes.getValue("Agent-Class")
        );
        assertEquals("true", attributes.getValue("Can-Redefine-Classes"));
        assertEquals("true", attributes.getValue("Can-Retransform-Classes"));
        assertEquals("1", attributes.getValue("TotalDebug-Agent-Protocol"));

        assertTrue(entries.contains(BOOTSTRAP_PACKAGE + "TotalDebugAgent.class"));
        assertTrue(entries.contains(BOOTSTRAP_PACKAGE + "AgentAccess.class"));
        assertTrue(entries.stream()
                .filter(name -> name.endsWith(".class"))
                .allMatch(name -> name.startsWith(BOOTSTRAP_PACKAGE)));
        assertFalse(entries.contains("module-info.class"));
        assertTrue(embeddedAgent.size() < EmbeddedRuntimeAgent.MAX_SIZE_BYTES);
    }
}
