package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.lang.instrument.UnmodifiableClassException;
import java.security.ProtectionDomain;
import java.util.IdentityHashMap;
import java.util.Map;

final class FakeInstrumentationFacade implements InstrumentationFacade {
    private final Class<?>[] loadedClasses;
    private final Map<Class<?>, byte[]> bytecode = new IdentityHashMap<>();
    private ClassFileTransformer transformer;
    private boolean failNextRedefinition;
    private int redefineCount;

    FakeInstrumentationFacade(Map<Class<?>, byte[]> bytecode) {
        this.loadedClasses = bytecode.keySet().toArray(Class<?>[]::new);
        bytecode.forEach((type, bytes) -> this.bytecode.put(type, bytes.clone()));
    }

    @Override
    public Class<?>[] getAllLoadedClasses() {
        return this.loadedClasses.clone();
    }

    @Override
    public boolean isModifiableClass(Class<?> type) {
        return this.bytecode.containsKey(type);
    }

    @Override
    public boolean isRedefineClassesSupported() {
        return true;
    }

    @Override
    public boolean isRetransformClassesSupported() {
        return true;
    }

    @Override
    public void addTransformer(ClassFileTransformer transformer, boolean canRetransform) {
        if (!canRetransform) {
            throw new AssertionError("Runtime transformer must support retransformation");
        }
        if (this.transformer != null) {
            throw new AssertionError("Only one transformer is expected in the test facade");
        }
        this.transformer = transformer;
    }

    @Override
    public boolean removeTransformer(ClassFileTransformer transformer) {
        if (this.transformer != transformer) {
            return false;
        }
        this.transformer = null;
        return true;
    }

    @Override
    public void retransformClasses(Class<?>... types) throws UnmodifiableClassException {
        for (Class<?> type : types) {
            byte[] current = requireBytecode(type);
            byte[] transformed = transform(type, current);
            if (transformed != null) {
                this.bytecode.put(type, transformed.clone());
            }
        }
    }

    @Override
    public void redefineClasses(ClassDefinition... definitions) throws UnmodifiableClassException {
        this.redefineCount++;
        if (this.failNextRedefinition) {
            this.failNextRedefinition = false;
            throw new UnmodifiableClassException("deliberate test failure");
        }
        for (ClassDefinition definition : definitions) {
            Class<?> type = definition.getDefinitionClass();
            requireBytecode(type);
            byte[] requested = definition.getDefinitionClassFile().clone();
            byte[] transformed = transform(type, requested);
            this.bytecode.put(type, transformed == null ? requested : transformed.clone());
        }
    }

    byte[] currentBytecode(Class<?> type) {
        return requireBytecode(type).clone();
    }

    void failNextRedefinition() {
        this.failNextRedefinition = true;
    }

    int redefineCount() {
        return this.redefineCount;
    }

    private byte[] transform(Class<?> type, byte[] bytes) {
        if (this.transformer == null) {
            throw new AssertionError("Runtime transformer was not installed");
        }
        try {
            return this.transformer.transform(
                    type.getModule(),
                    type.getClassLoader(),
                    type.getName().replace('.', '/'),
                    type,
                    protectionDomain(type),
                    bytes.clone()
            );
        } catch (IllegalClassFormatException exception) {
            throw new AssertionError(exception);
        }
    }

    private byte[] requireBytecode(Class<?> type) {
        byte[] bytes = this.bytecode.get(type);
        if (bytes == null) {
            throw new AssertionError("No test bytecode for " + type.getName());
        }
        return bytes;
    }

    private static ProtectionDomain protectionDomain(Class<?> type) {
        return type.getProtectionDomain();
    }
}
