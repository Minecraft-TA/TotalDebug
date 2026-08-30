package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.lang.instrument.UnmodifiableClassException;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

final class FakeInstrumentationFacade implements InstrumentationFacade {
    private final Class<?>[] loadedClasses;
    private final Map<Class<?>, byte[]> bytecode = new IdentityHashMap<>();
    private final Set<Class<?>> unmodifiable = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<TransformerRegistration> transformers = new ArrayList<>();
    private boolean failNextRedefinition;
    private boolean failNextTransformerRemoval;
    private int redefineCount;
    private int retransformCount;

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
        return this.bytecode.containsKey(type) && !this.unmodifiable.contains(type);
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
        this.transformers.add(new TransformerRegistration(transformer, canRetransform));
    }

    @Override
    public boolean removeTransformer(ClassFileTransformer transformer) {
        if (this.failNextTransformerRemoval) {
            this.failNextTransformerRemoval = false;
            return false;
        }
        return this.transformers.removeIf(registration -> registration.transformer == transformer);
    }

    @Override
    public void retransformClasses(Class<?>... types) throws UnmodifiableClassException {
        this.retransformCount++;
        for (Class<?> type : types) {
            requireModifiable(type);
            byte[] transformed = transform(type, requireBytecode(type));
            this.bytecode.put(type, transformed);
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
            requireModifiable(type);
            this.bytecode.put(type, transform(type, definition.getDefinitionClassFile()));
        }
    }

    byte[] currentBytecode(Class<?> type) {
        return requireBytecode(type).clone();
    }

    void addExternalTransformer(BiFunction<Class<?>, byte[], byte[]> transformer) {
        addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(
                    Module module,
                    ClassLoader loader,
                    String className,
                    Class<?> classBeingRedefined,
                    ProtectionDomain protectionDomain,
                    byte[] classfileBuffer
            ) {
                return transformer.apply(classBeingRedefined, classfileBuffer);
            }
        }, true);
    }

    void simulateExternalRedefinition(Class<?> type, byte[] bytes) {
        this.bytecode.put(type, transform(type, bytes));
    }

    void markUnmodifiable(Class<?> type) {
        this.unmodifiable.add(type);
    }

    void failNextRedefinition() {
        this.failNextRedefinition = true;
    }

    void failNextTransformerRemoval() {
        this.failNextTransformerRemoval = true;
    }

    int redefineCount() {
        return this.redefineCount;
    }

    int retransformCount() {
        return this.retransformCount;
    }

    private byte[] transform(Class<?> type, byte[] source) {
        byte[] current = source.clone();
        for (TransformerRegistration registration : List.copyOf(this.transformers)) {
            try {
                byte[] transformed = registration.transformer.transform(
                        type.getModule(),
                        type.getClassLoader(),
                        type.getName().replace('.', '/'),
                        type,
                        protectionDomain(type),
                        current.clone()
                );
                if (transformed != null) {
                    current = transformed.clone();
                }
            } catch (IllegalClassFormatException exception) {
                throw new AssertionError(exception);
            }
        }
        return current;
    }

    private void requireModifiable(Class<?> type) throws UnmodifiableClassException {
        requireBytecode(type);
        if (this.unmodifiable.contains(type)) {
            throw new UnmodifiableClassException(type.getName());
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

    private record TransformerRegistration(ClassFileTransformer transformer, boolean canRetransform) {
    }
}
