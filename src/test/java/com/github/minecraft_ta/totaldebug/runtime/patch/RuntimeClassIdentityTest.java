package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.junit.jupiter.api.Test;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class RuntimeClassIdentityTest {
    @Test
    void distinguishesTheSameBinaryNameFromDifferentClassLoaders() {
        String binaryName = "test.runtime.Duplicate";
        byte[] bytes = RuntimePatchTestBytecode.classWithValueMethod(
                binaryName.replace('.', '/'),
                1,
                false,
                false
        );
        Class<?> first = new DefiningClassLoader().define(binaryName, bytes);
        Class<?> second = new DefiningClassLoader().define(binaryName, bytes);
        Map<Class<?>, byte[]> classes = new IdentityHashMap<>();
        classes.put(first, bytes);
        classes.put(second, bytes);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(classes);

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            List<RuntimeClassDescriptor> firstLookup = service.findLoadedClasses(binaryName);
            List<RuntimeClassDescriptor> secondLookup = service.findLoadedClasses(binaryName);

            assertEquals(2, firstLookup.size());
            assertNotEquals(firstLookup.get(0).id(), firstLookup.get(1).id());
            assertNotEquals(
                    firstLookup.get(0).classLoaderIdentityHash(),
                    firstLookup.get(1).classLoaderIdentityHash()
            );
            assertEquals(firstLookup.get(0).id(), secondLookup.get(0).id());
            assertEquals(firstLookup.get(1).id(), secondLookup.get(1).id());
        }
    }

    private static final class DefiningClassLoader extends ClassLoader {
        private DefiningClassLoader() {
            super(null);
        }

        private Class<?> define(String binaryName, byte[] bytecode) {
            return defineClass(binaryName, bytecode, 0, bytecode.length);
        }
    }
}
