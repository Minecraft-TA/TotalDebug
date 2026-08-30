package com.github.minecraft_ta.totaldebug.runtime.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmbeddedAgentBootstrapTest {
    private static final String AGENT_CLASS =
            "com.github.minecraft_ta.totaldebug.agentbootstrap.TotalDebugAgent";
    private static final String ACCESS_CLASS =
            "com.github.minecraft_ta.totaldebug.agentbootstrap.AgentAccess";

    @TempDir
    Path temporaryDirectory;

    @Test
    void agentmainParsesMetadataAndInstallsIdempotently() throws Exception {
        EmbeddedRuntimeAgent embeddedAgent = EmbeddedRuntimeAgent.load();
        Instrumentation instrumentation = instrumentation();

        try (URLClassLoader classLoader = isolatedAgentClassLoader(embeddedAgent)) {
            Class<?> agentClass = classLoader.loadClass(AGENT_CLASS);
            Method agentmain = agentClass.getMethod("agentmain", String.class, Instrumentation.class);
            String arguments = "protocol=1;sha256=" + embeddedAgent.sha256().toUpperCase();

            agentmain.invoke(null, arguments, instrumentation);
            agentmain.invoke(null, arguments, instrumentation);

            Class<?> accessClass = classLoader.loadClass(ACCESS_CLASS);
            assertSame(instrumentation, accessClass.getMethod("instrumentation").invoke(null));
            assertEquals(1, accessClass.getMethod("protocolVersion").invoke(null));
            assertEquals(embeddedAgent.sha256(), accessClass.getMethod("artifactSha256").invoke(null));
        }
    }

    @Test
    void rejectsASecondInstallationWithDifferentMetadata() throws Exception {
        EmbeddedRuntimeAgent embeddedAgent = EmbeddedRuntimeAgent.load();
        Instrumentation instrumentation = instrumentation();

        try (URLClassLoader classLoader = isolatedAgentClassLoader(embeddedAgent)) {
            Method agentmain = classLoader.loadClass(AGENT_CLASS)
                    .getMethod("agentmain", String.class, Instrumentation.class);
            agentmain.invoke(null, "protocol=1;sha256=" + embeddedAgent.sha256(), instrumentation);

            InvocationTargetException exception = assertThrows(
                    InvocationTargetException.class,
                    () -> agentmain.invoke(null, "protocol=1;sha256=" + "0".repeat(64), instrumentation)
            );

            assertInstanceOf(IllegalStateException.class, exception.getCause());
        }
    }

    @Test
    void rejectsIncompleteAttachArguments() throws Exception {
        EmbeddedRuntimeAgent embeddedAgent = EmbeddedRuntimeAgent.load();

        try (URLClassLoader classLoader = isolatedAgentClassLoader(embeddedAgent)) {
            Method agentmain = classLoader.loadClass(AGENT_CLASS)
                    .getMethod("agentmain", String.class, Instrumentation.class);
            InvocationTargetException exception = assertThrows(
                    InvocationTargetException.class,
                    () -> agentmain.invoke(null, "protocol=1", instrumentation())
            );

            assertInstanceOf(IllegalArgumentException.class, exception.getCause());
            assertEquals(
                    "TotalDebug agent arguments require protocol and sha256",
                    exception.getCause().getMessage()
            );
        }
    }

    private URLClassLoader isolatedAgentClassLoader(EmbeddedRuntimeAgent embeddedAgent) throws Exception {
        Path agentJar = Files.write(this.temporaryDirectory.resolve("agent-" + System.nanoTime() + ".jar"),
                embeddedAgent.jarBytes());
        return new URLClassLoader(
                new java.net.URL[]{agentJar.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()
        );
    }

    private static Instrumentation instrumentation() {
        return (Instrumentation) Proxy.newProxyInstance(
                ClassLoader.getPlatformClassLoader(),
                new Class<?>[]{Instrumentation.class},
                (proxy, method, arguments) -> defaultValue(method.getReturnType())
        );
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        return null;
    }
}
