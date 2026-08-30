package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeClassPatchServiceTest {
    @Test
    void reusesACleanSnapshotWithoutRetransforming() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot first = service.readCurrent(classId);
            RuntimeClassSnapshot second = service.readCurrent(classId);

            assertEquals(1, instrumentation.retransformCount());
            assertEquals(first.revision(), second.revision());
            assertEquals(first.sha256(), second.sha256());
            assertEquals(
                    RuntimeClassCaptureProvenance.RETRANSFORMED_AT_JAVA_TRANSFORMER_TAIL,
                    second.provenance()
            );
        }
    }

    @Test
    void readsTheManagedReplacementWhileAPatchIsActive() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot original = service.readCurrent(classId);
            RuntimeClassPatchTransaction transaction = service.replace(
                    classId,
                    original.revision(),
                    original.sha256(),
                    replacement
            );

            RuntimeClassSnapshot applied = service.readCurrent(classId);

            assertEquals(1, instrumentation.retransformCount());
            assertEquals(transaction.afterRevision(), applied.revision());
            assertEquals(RuntimeClassCaptureProvenance.TOTALDEBUG_REDEFINED, applied.provenance());
            assertArrayEquals(replacement, applied.bytecode());
        }
    }

    @Test
    void recapturesADirtyClassWhenNoPatchIsActive() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] external = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot first = service.readCurrent(classId);
            instrumentation.simulateExternalRedefinition(Fixture.class, external);

            RuntimeClassSnapshot refreshed = service.readCurrent(classId);

            assertEquals(2, instrumentation.retransformCount());
            assertTrue(refreshed.revision() > first.revision());
            assertArrayEquals(external, refreshed.bytecode());
        }
    }

    @Test
    void refusesToRecaptureADirtyClassWithAnActivePatch() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        byte[] external = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 3);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot original = service.readCurrent(classId);
            service.replace(classId, original.revision(), original.sha256(), replacement);
            instrumentation.simulateExternalRedefinition(Fixture.class, external);

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.readCurrent(classId)
            );

            assertEquals(RuntimeClassFailureCode.EXTERNAL_MODIFICATION, exception.code());
            assertEquals(1, instrumentation.retransformCount());
        }
    }

    @Test
    void revisionsIncreaseAcrossCaptureApplyAndRollback() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot captured = service.readCurrent(classId);
            RuntimeClassPatchTransaction transaction = service.replace(
                    classId,
                    captured.revision(),
                    captured.sha256(),
                    replacement
            );
            RuntimeClassSnapshot applied = service.readCurrent(classId);
            service.rollback(transaction.id());
            RuntimeClassSnapshot rolledBack = service.readCurrent(classId);

            assertEquals(1, captured.revision());
            assertEquals(2, transaction.afterRevision());
            assertEquals(2, applied.revision());
            assertEquals(3, rolledBack.revision());
            assertEquals(RuntimeClassCaptureProvenance.TOTALDEBUG_ROLLED_BACK, rolledBack.provenance());
        }
    }

    @Test
    void movesItsObserverBehindTransformersRegisteredAfterTheService() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] transformed = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            instrumentation.addExternalTransformer((type, bytes) -> type == Fixture.class ? transformed : null);

            RuntimeClassSnapshot snapshot = service.readCurrent(findFixture(service).id());

            assertArrayEquals(transformed, snapshot.bytecode());
            assertArrayEquals(transformed, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void failsClosedWhenTheObserverCannotMoveToTheTransformerTail() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            instrumentation.failNextTransformerRemoval();

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.readCurrent(classId)
            );

            assertEquals(RuntimeClassFailureCode.INTERNAL_FAILURE, exception.code());
            assertEquals(0, instrumentation.retransformCount());
        }
    }

    @Test
    void mutationGuardCanExpireAfterValidationWithoutCallingTheJvm() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.readCurrent(classId);

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.replace(
                            classId,
                            snapshot.revision(),
                            snapshot.sha256(),
                            replacement,
                            () -> {
                                throw new RuntimeClassPatchException(
                                        RuntimeClassFailureCode.DEADLINE_EXCEEDED,
                                        "expired"
                                );
                            }
                    )
            );

            assertEquals(RuntimeClassFailureCode.DEADLINE_EXCEEDED, exception.code());
            assertEquals(0, instrumentation.redefineCount());
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));
        }
    }

    @Test
    void reportsStableCodesForMissingAndUnmodifiableClasses() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassPatchException missing = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.readCurrent(new RuntimeClassId(UUID.randomUUID()))
            );
            assertEquals(RuntimeClassFailureCode.NOT_LOADED, missing.code());

            RuntimeClassId classId = findFixture(service).id();
            instrumentation.markUnmodifiable(Fixture.class);
            RuntimeClassPatchException unmodifiable = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.readCurrent(classId)
            );
            assertEquals(RuntimeClassFailureCode.UNMODIFIABLE, unmodifiable.code());
        }
    }

    @Test
    void rejectsAStaleRevisionEvenWhenTheHashMatches() {
        byte[] current = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 1);
        byte[] replacement = RuntimePatchTestBytecode.classWithValueMethod(Fixture.class, 2);
        FakeInstrumentationFacade instrumentation = new FakeInstrumentationFacade(Map.of(Fixture.class, current));

        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            RuntimeClassId classId = findFixture(service).id();
            RuntimeClassSnapshot snapshot = service.readCurrent(classId);

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.replace(
                            classId,
                            snapshot.revision() + 1,
                            snapshot.sha256(),
                            replacement
                    )
            );

            assertEquals(RuntimeClassFailureCode.STALE_REVISION_OR_HASH, exception.code());
            assertEquals(0, instrumentation.redefineCount());
        }
    }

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
                    snapshot.revision(),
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
            RuntimeClassSnapshot snapshot = service.capture(classId);

            RuntimeClassPatchException exception = assertThrows(
                    RuntimeClassPatchException.class,
                    () -> service.replace(classId, snapshot.revision(), "00".repeat(32), replacement)
            );

            assertTrue(exception.getMessage().contains("Stale replacement"));
            assertEquals(RuntimeClassFailureCode.STALE_REVISION_OR_HASH, exception.code());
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
                    () -> service.replace(classId, snapshot.revision(), snapshot.sha256(), replacement)
            );
            assertArrayEquals(current, instrumentation.currentBytecode(Fixture.class));

            RuntimeClassPatchTransaction retry = service.replace(
                    classId,
                    snapshot.revision(),
                    snapshot.sha256(),
                    replacement
            );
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
            RuntimeClassPatchTransaction applied = service.replace(
                    classId,
                    snapshot.revision(),
                    snapshot.sha256(),
                    replacement
            );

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
            RuntimeClassPatchTransaction firstTransaction = service.replace(
                    classId,
                    snapshot.revision(),
                    snapshot.sha256(),
                    second
            );
            RuntimeClassPatchTransaction secondTransaction = service.replace(
                    classId,
                    firstTransaction.afterRevision(),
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

            RuntimeClassPatchTransaction transaction = service.replace(
                    classId,
                    snapshot.revision(),
                    snapshot.sha256(),
                    replacement
            );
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
