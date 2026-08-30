package com.github.minecraft_ta.totaldebug.runtime.agent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeInstrumentationBridgeTest {
    private static final ClassLoader TEST_CLASS_LOADER = RuntimeInstrumentationBridgeTest.class.getClassLoader();
    private static final String ACCESS_CLASS = FakeAgentAccess.class.getName();

    private EmbeddedRuntimeAgent embeddedAgent;

    @BeforeEach
    void setUp() {
        this.embeddedAgent = EmbeddedRuntimeAgent.fromBytes(new byte[]{1, 2, 3});
        FakeAgentAccess.protocolVersion = 1;
        FakeAgentAccess.artifactSha256 = this.embeddedAgent.sha256();
        FakeAgentAccess.instrumentation = instrumentation(true, true);
    }

    @Test
    void returnsTheValidatedSystemLoadedInstrumentation() {
        RuntimeInstrumentationCapabilities capabilities = RuntimeInstrumentationBridge.connect(
                this.embeddedAgent,
                TEST_CLASS_LOADER,
                ACCESS_CLASS
        );

        assertSame(FakeAgentAccess.instrumentation, capabilities.instrumentation());
        assertEquals(1, capabilities.protocolVersion());
        assertEquals(this.embeddedAgent.sha256(), capabilities.artifactSha256());
        assertTrue(capabilities.redefineClasses());
        assertTrue(capabilities.retransformClasses());
    }

    @Test
    void rejectsAProtocolMismatch() {
        FakeAgentAccess.protocolVersion = 2;

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> RuntimeInstrumentationBridge.connect(this.embeddedAgent, TEST_CLASS_LOADER, ACCESS_CLASS)
        );

        assertTrue(exception.getMessage().contains("protocol 2 does not match 1"));
    }

    @Test
    void rejectsAnArtifactHashMismatch() {
        FakeAgentAccess.artifactSha256 = "0".repeat(64);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> RuntimeInstrumentationBridge.connect(this.embeddedAgent, TEST_CLASS_LOADER, ACCESS_CLASS)
        );

        assertTrue(exception.getMessage().contains("hash does not match"));
    }

    @Test
    void rejectsMissingInstrumentation() {
        FakeAgentAccess.instrumentation = null;

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> RuntimeInstrumentationBridge.connect(this.embeddedAgent, TEST_CLASS_LOADER, ACCESS_CLASS)
        );

        assertTrue(exception.getMessage().contains("did not provide Instrumentation"));
    }

    @Test
    void rejectsMissingJvmCapabilities() {
        FakeAgentAccess.instrumentation = instrumentation(true, false);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> RuntimeInstrumentationBridge.connect(this.embeddedAgent, TEST_CLASS_LOADER, ACCESS_CLASS)
        );

        assertTrue(exception.getMessage().contains("requires class redefinition and retransformation"));
    }

    @Test
    void rejectsAClassResolvedFromTheParentOfTheExpectedLoader() {
        ClassLoader delegatingChild = new ClassLoader(TEST_CLASS_LOADER) {
        };

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> RuntimeInstrumentationBridge.connect(this.embeddedAgent, delegatingChild, ACCESS_CLASS)
        );

        assertTrue(exception.getMessage().contains("not loaded by the system classloader"));
    }

    private static Instrumentation instrumentation(boolean redefineClasses, boolean retransformClasses) {
        return (Instrumentation) Proxy.newProxyInstance(
                TEST_CLASS_LOADER,
                new Class<?>[]{Instrumentation.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "isRedefineClassesSupported" -> redefineClasses;
                    case "isRetransformClassesSupported" -> retransformClasses;
                    default -> defaultValue(method.getReturnType());
                }
        );
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        return null;
    }

    public static final class FakeAgentAccess {
        private static Instrumentation instrumentation;
        private static int protocolVersion;
        private static String artifactSha256;

        private FakeAgentAccess() {
        }

        public static Instrumentation instrumentation() {
            return instrumentation;
        }

        public static int protocolVersion() {
            return protocolVersion;
        }

        public static String artifactSha256() {
            return artifactSha256;
        }
    }
}
