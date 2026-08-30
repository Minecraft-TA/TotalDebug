package com.github.minecraft_ta.totaldebug.runtime.agent;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Objects;

public final class RuntimeInstrumentationBridge {
    public static final int AGENT_PROTOCOL_VERSION = 1;
    public static final String AGENT_ACCESS_CLASS =
            "com.github.minecraft_ta.totaldebug.agentbootstrap.AgentAccess";

    private RuntimeInstrumentationBridge() {
    }

    public static RuntimeInstrumentationCapabilities connect(EmbeddedRuntimeAgent embeddedAgent) {
        return connect(embeddedAgent, ClassLoader.getSystemClassLoader(), AGENT_ACCESS_CLASS);
    }

    static RuntimeInstrumentationCapabilities connect(
            EmbeddedRuntimeAgent embeddedAgent,
            ClassLoader systemClassLoader,
            String accessClassName
    ) {
        Objects.requireNonNull(embeddedAgent, "embeddedAgent");
        Objects.requireNonNull(systemClassLoader, "systemClassLoader");
        Objects.requireNonNull(accessClassName, "accessClassName");

        Class<?> accessClass;
        try {
            accessClass = Class.forName(accessClassName, true, systemClassLoader);
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException("TotalDebug runtime agent is not installed", exception);
        }
        if (accessClass.getClassLoader() != systemClassLoader) {
            throw new IllegalStateException("TotalDebug AgentAccess was not loaded by the system classloader");
        }
        if (accessClass.getModule().isNamed()) {
            throw new IllegalStateException("TotalDebug AgentAccess must be loaded in an unnamed module");
        }

        int protocolVersion = invokeInt(accessClass, "protocolVersion");
        if (protocolVersion != AGENT_PROTOCOL_VERSION) {
            throw new IllegalStateException(
                    "TotalDebug runtime agent protocol " + protocolVersion
                            + " does not match " + AGENT_PROTOCOL_VERSION
            );
        }

        String artifactSha256 = invokeString(accessClass, "artifactSha256");
        if (!embeddedAgent.sha256().equals(artifactSha256)) {
            throw new IllegalStateException(
                    "TotalDebug runtime agent hash does not match the embedded agent artifact"
            );
        }

        Instrumentation instrumentation = invokeInstrumentation(accessClass);
        if (instrumentation == null) {
            throw new IllegalStateException("TotalDebug runtime agent did not provide Instrumentation");
        }

        boolean redefineClasses = instrumentation.isRedefineClassesSupported();
        boolean retransformClasses = instrumentation.isRetransformClassesSupported();
        if (!redefineClasses || !retransformClasses) {
            throw new IllegalStateException(
                    "TotalDebug runtime patching requires class redefinition and retransformation support"
            );
        }

        return new RuntimeInstrumentationCapabilities(
                instrumentation,
                protocolVersion,
                artifactSha256,
                redefineClasses,
                retransformClasses
        );
    }

    private static Instrumentation invokeInstrumentation(Class<?> accessClass) {
        Object value = invoke(accessClass, "instrumentation");
        if (value == null) {
            return null;
        }
        if (!(value instanceof Instrumentation instrumentation)) {
            throw new IllegalStateException("TotalDebug AgentAccess returned an invalid Instrumentation value");
        }
        return instrumentation;
    }

    private static int invokeInt(Class<?> accessClass, String methodName) {
        Object value = invoke(accessClass, methodName);
        if (!(value instanceof Integer integer)) {
            throw new IllegalStateException("TotalDebug AgentAccess returned an invalid " + methodName + " value");
        }
        return integer;
    }

    private static String invokeString(Class<?> accessClass, String methodName) {
        Object value = invoke(accessClass, methodName);
        if (!(value instanceof String string)) {
            throw new IllegalStateException("TotalDebug AgentAccess returned an invalid " + methodName + " value");
        }
        return string;
    }

    private static Object invoke(Class<?> accessClass, String methodName) {
        try {
            Method method = accessClass.getMethod(methodName);
            if (!Modifier.isStatic(method.getModifiers())) {
                throw new IllegalStateException("TotalDebug AgentAccess method is not static: " + methodName);
            }
            return method.invoke(null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(
                    "Could not read TotalDebug runtime agent state through " + methodName,
                    exception
            );
        }
    }
}
