package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeClassPatchServiceTest {
    @Test
    void replacesACompatibleClassBody() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.capture(classId);

            RuntimeClassPatchTransaction transaction = service.replace(
                    classId,
                    snapshot.sha256(),
                    replacement
            );

            assertEquals(RuntimeClassPatchTransaction.State.APPLIED, transaction.state());
            assertEquals(snapshot.sha256(), transaction.beforeSha256());
            assertNotEquals(transaction.beforeSha256(), transaction.afterSha256());
            assertArrayEquals(replacement, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void rejectsAStaleManagedHashWithoutCallingTheJvm() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            service.capture(classId);

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.replace(classId, "00".repeat(32), replacement)
            );

            assertTrue(exception.getMessage().contains("Stale replacement"));
            assertEquals(0, instrumentation.redefineCount());
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void failedRedefinitionLeavesManagedAndJvmStateUnchanged() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.capture(classId);
            instrumentation.failNextRedefinition();

            assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.replace(classId, snapshot.sha256(), replacement)
            );
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));

            RuntimeClassPatchTransaction retry = service.replace(classId, snapshot.sha256(), replacement);
            assertEquals(RuntimeClassPatchTransaction.State.APPLIED, retry.state());
            assertArrayEquals(replacement, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void rollsBackTheLatestAppliedTransaction() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.capture(classId);
            RuntimeClassPatchTransaction applied = service.replace(classId, snapshot.sha256(), replacement);

            RuntimeClassPatchTransaction rolledBack = service.rollback(applied.id());

            assertEquals(RuntimeClassPatchTransaction.State.ROLLED_BACK, rolledBack.state());
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));
            assertThrows(RuntimeClassPatchException.class, () -> service.rollback(applied.id()));
        }
    }

    @Test
    void onlyTheLatestAppliedTransactionCanBeRolledBack() {
        byte[] first = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] second = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        byte[] third = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 3);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, first));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.capture(classId);
            RuntimeClassPatchTransaction firstTransaction = service.replace(classId, snapshot.sha256(), second);
            RuntimeClassPatchTransaction secondTransaction = service.replace(
                    classId,
                    firstTransaction.afterSha256(),
                    third
            );

            assertThrows(RuntimeClassPatchException.class, () -> service.rollback(firstTransaction.id()));
            RuntimeClassPatchTransaction rolledBack = service.rollback(secondTransaction.id());

            assertEquals(RuntimeClassPatchTransaction.State.ROLLED_BACK, rolledBack.state());
            assertArrayEquals(second, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void snapshotsAndTransactionsDefendTheirByteArrays() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.capture(classId);
            byte[] exposedSnapshot = snapshot.bytecode();
            Arrays.fill(exposedSnapshot, (byte) 0);

            RuntimeClassPatchTransaction transaction = service.replace(classId, snapshot.sha256(), replacement);
            byte[] exposedBefore = transaction.beforeBytecode();
            byte[] exposedAfter = transaction.afterBytecode();
            Arrays.fill(exposedBefore, (byte) 0);
            Arrays.fill(exposedAfter, (byte) 0);

            RuntimeClassPatchTransaction rolledBack = service.rollback(transaction.id());
            assertArrayEquals(current, rolledBack.beforeBytecode());
            assertArrayEquals(replacement, rolledBack.afterBytecode());
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));
        }
    }

    private static RuntimeClassDescriptor findFixture(RuntimeClassPatchService service) {
        return service.findLoadedClasses(Fixture.class.getName()).getFirst();
    }

    public static class Fixture {
        public int value() {
            return 1;
        }
    }
}
