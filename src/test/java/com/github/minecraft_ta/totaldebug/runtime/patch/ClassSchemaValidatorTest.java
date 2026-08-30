package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClassSchemaValidatorTest {
    private static final String CLASS_NAME = "test/SchemaFixture";

    @Test
    void acceptsMethodBodyChanges() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 1, false, false);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 2, false, false);

        assertDoesNotThrow(() -> ClassSchemaValidator.requireCompatible(current, replacement));
    }

    @Test
    void rejectsAddedMethods() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 1, false, false);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 2, false, true);

        RuntimeClassPatchException exception = assertThrows(
                RuntimeClassPatchException.class,
                () -> ClassSchemaValidator.requireCompatible(current, replacement)
        );

        assertTrue(exception.getMessage().contains("methods"));
    }

    @Test
    void rejectsAddedFields() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 1, false, false);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(CLASS_NAME, 2, true, false);

        RuntimeClassPatchException exception = assertThrows(
                RuntimeClassPatchException.class,
                () -> ClassSchemaValidator.requireCompatible(current, replacement)
        );

        assertTrue(exception.getMessage().contains("fields"));
    }
}
