package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;

interface InstrumentationFacade {
    Class<?>[] getAllLoadedClasses();

    boolean isModifiableClass(Class<?> type);

    boolean isRedefineClassesSupported();

    boolean isRetransformClassesSupported();

    void addTransformer(ClassFileTransformer transformer, boolean canRetransform);

    boolean removeTransformer(ClassFileTransformer transformer);

    void retransformClasses(Class<?>... types) throws UnmodifiableClassException;

    void redefineClasses(ClassDefinition... definitions)
            throws ClassNotFoundException, UnmodifiableClassException;

    final class Jvm implements InstrumentationFacade {
        private final Instrumentation instrumentation;

        Jvm(Instrumentation instrumentation) {
            this.instrumentation = instrumentation;
        }

        @Override
        public Class<?>[] getAllLoadedClasses() {
            return this.instrumentation.getAllLoadedClasses();
        }

        @Override
        public boolean isModifiableClass(Class<?> type) {
            return this.instrumentation.isModifiableClass(type);
        }

        @Override
        public boolean isRedefineClassesSupported() {
            return this.instrumentation.isRedefineClassesSupported();
        }

        @Override
        public boolean isRetransformClassesSupported() {
            return this.instrumentation.isRetransformClassesSupported();
        }

        @Override
        public void addTransformer(ClassFileTransformer transformer, boolean canRetransform) {
            this.instrumentation.addTransformer(transformer, canRetransform);
        }

        @Override
        public boolean removeTransformer(ClassFileTransformer transformer) {
            return this.instrumentation.removeTransformer(transformer);
        }

        @Override
        public void retransformClasses(Class<?>... types) throws UnmodifiableClassException {
            this.instrumentation.retransformClasses(types);
        }

        @Override
        public void redefineClasses(ClassDefinition... definitions)
                throws ClassNotFoundException, UnmodifiableClassException {
            this.instrumentation.redefineClasses(definitions);
        }
    }
}
