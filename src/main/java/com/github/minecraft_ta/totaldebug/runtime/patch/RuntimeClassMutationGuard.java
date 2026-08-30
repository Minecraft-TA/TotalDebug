package com.github.minecraft_ta.totaldebug.runtime.patch;

/** Rechecks request authority immediately before a JVM retransformation or redefinition. */
@FunctionalInterface
public interface RuntimeClassMutationGuard {
    RuntimeClassMutationGuard ALLOW = () -> { };

    void requireAllowed();
}
