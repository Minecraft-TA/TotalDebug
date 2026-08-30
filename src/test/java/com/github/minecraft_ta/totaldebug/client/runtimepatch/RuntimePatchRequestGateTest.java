package com.github.minecraft_ta.totaldebug.client.runtimepatch;

import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassFailureCode;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimePatchRequestGateTest {
    @Test
    void admitsOnlyOneRequestUntilItCompletes() {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long epoch = gate.beginSession();

        RuntimePatchRequestGate.AdmissionResult first = gate.tryAcquire(epoch, 2_000);
        RuntimePatchRequestGate.AdmissionResult second = gate.tryAcquire(epoch, 2_000);

        assertTrue(first.accepted());
        assertFalse(second.accepted());
        assertEquals(RuntimeClassFailureCode.BUSY, second.failureCode());

        first.admission().close();
        RuntimePatchRequestGate.AdmissionResult third = gate.tryAcquire(epoch, 2_000);
        assertTrue(third.accepted());
        third.admission().close();
    }

    @Test
    void rejectsExpiredDeadlinesBeforeAdmission() {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long epoch = gate.beginSession();

        RuntimePatchRequestGate.AdmissionResult result = gate.tryAcquire(epoch, 1_000);

        assertFalse(result.accepted());
        assertEquals(RuntimeClassFailureCode.DEADLINE_EXCEEDED, result.failureCode());
    }

    @Test
    void admittedRequestExpiresAgainstTheMonotonicDeadline() {
        MutableClock clock = new MutableClock(1_000, 10);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long epoch = gate.beginSession();
        RuntimePatchRequestGate.Admission admission = gate.tryAcquire(epoch, 1_500).admission();
        clock.nanos.set(500_000_010L);

        RuntimeClassPatchException exception = assertThrows(
                RuntimeClassPatchException.class,
                admission::requireCurrent
        );

        assertEquals(RuntimeClassFailureCode.DEADLINE_EXCEEDED, exception.code());
        admission.close();
    }

    @Test
    void disconnectedQueuedRequestCannotBecomeCurrentInTheNextSession() {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long firstEpoch = gate.beginSession();
        RuntimePatchRequestGate.Admission admission = gate.tryAcquire(firstEpoch, 2_000).admission();

        gate.endSession();
        long secondEpoch = gate.beginSession();

        RuntimeClassPatchException exception = assertThrows(
                RuntimeClassPatchException.class,
                admission::requireCurrent
        );

        assertEquals(RuntimeClassFailureCode.SESSION_EXPIRED, exception.code());
        assertTrue(gate.isCurrentSession(secondEpoch));
        admission.close();
        RuntimePatchRequestGate.AdmissionResult next = gate.tryAcquire(secondEpoch, 2_000);
        assertTrue(next.accepted());
        next.admission().close();
    }

    @Test
    void rejectsCommandsThatEchoAnOldSessionEpoch() {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long oldEpoch = gate.beginSession();
        gate.endSession();
        gate.beginSession();

        RuntimePatchRequestGate.AdmissionResult result = gate.tryAcquire(oldEpoch, 2_000);

        assertFalse(result.accepted());
        assertEquals(RuntimeClassFailureCode.SESSION_EXPIRED, result.failureCode());
    }

    @Test
    void fastReconnectRemovesQueuedCommandAndAcceptsNewLifecycleWork() throws Exception {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long oldEpoch = gate.beginSession();
        RuntimePatchRequestGate.Admission oldAdmission = gate.tryAcquire(oldEpoch, 2_000).admission();
        ThreadPoolExecutor worker = ClientRuntimePatchController.createWorker();
        CountDownLatch workerOccupied = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        CountDownLatch newLifecycleRan = new CountDownLatch(1);
        AtomicBoolean oldCommandRan = new AtomicBoolean();

        try {
            worker.execute(() -> {
                workerOccupied.countDown();
                await(releaseWorker);
            });
            assertTrue(workerOccupied.await(5, TimeUnit.SECONDS));
            worker.execute(new ClientRuntimePatchController.CommandTask(
                    oldAdmission,
                    () -> oldCommandRan.set(true)
            ));
            assertEquals(1, worker.getQueue().size());

            gate.endSession();
            ClientRuntimePatchController.cancelQueuedCommands(worker);
            long newEpoch = gate.beginSession();
            assertTrue(worker.getQueue().isEmpty());

            worker.execute(newLifecycleRan::countDown);
            releaseWorker.countDown();

            assertTrue(newLifecycleRan.await(5, TimeUnit.SECONDS));
            assertFalse(oldCommandRan.get());
            RuntimeClassPatchException expired = assertThrows(
                    RuntimeClassPatchException.class,
                    oldAdmission::requireCurrent
            );
            assertEquals(RuntimeClassFailureCode.SESSION_EXPIRED, expired.code());

            RuntimePatchRequestGate.AdmissionResult next = gate.tryAcquire(newEpoch, 2_000);
            assertTrue(next.accepted());
            next.admission().close();
        } finally {
            releaseWorker.countDown();
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void commandAdmittedBeforeDisconnectCannotEnqueueAfterSessionCleanup() throws Exception {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long oldEpoch = gate.beginSession();
        RuntimePatchRequestGate.Admission oldAdmission = gate.tryAcquire(oldEpoch, 2_000).admission();
        ThreadPoolExecutor worker = ClientRuntimePatchController.createWorker();
        CountDownLatch workerOccupied = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        CountDownLatch newLifecycleRan = new CountDownLatch(1);
        AtomicBoolean oldCommandRan = new AtomicBoolean();

        try {
            worker.execute(() -> {
                workerOccupied.countDown();
                await(releaseWorker);
            });
            assertTrue(workerOccupied.await(5, TimeUnit.SECONDS));

            ClientRuntimePatchController.CommandTask oldCommand =
                    new ClientRuntimePatchController.CommandTask(
                            oldAdmission,
                            () -> oldCommandRan.set(true)
                    );

            RuntimeClassPatchException removedFailure =
                    ClientRuntimePatchController.enqueueCommand(worker, oldCommand, () -> {
                        gate.endSession();
                        ClientRuntimePatchController.cancelQueuedCommands(worker);
                    });
            assertNotNull(removedFailure);
            assertEquals(RuntimeClassFailureCode.SESSION_EXPIRED, removedFailure.code());
            assertEquals(
                    ClientRuntimePatchController.CommandTask.State.CANCELED,
                    oldCommand.state()
            );
            assertTrue(worker.getQueue().isEmpty());

            long newEpoch = gate.beginSession();
            worker.execute(newLifecycleRan::countDown);
            releaseWorker.countDown();

            assertTrue(newLifecycleRan.await(5, TimeUnit.SECONDS));
            assertFalse(oldCommandRan.get());
            RuntimePatchRequestGate.AdmissionResult next = gate.tryAcquire(newEpoch, 2_000);
            assertTrue(next.accepted());
            next.admission().close();
        } finally {
            releaseWorker.countDown();
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void runningCommandKeepsTerminalResponseOwnershipWhenSessionEnds() throws Exception {
        MutableClock clock = new MutableClock(1_000, 0);
        RuntimePatchRequestGate gate = new RuntimePatchRequestGate(clock::millis, clock::nanos);
        long epoch = gate.beginSession();
        RuntimePatchRequestGate.Admission admission = gate.tryAcquire(epoch, 2_000).admission();
        ThreadPoolExecutor worker = ClientRuntimePatchController.createWorker();
        CountDownLatch commandStarted = new CountDownLatch(1);
        CountDownLatch sessionEnded = new CountDownLatch(1);
        CountDownLatch commandFinished = new CountDownLatch(1);
        AtomicInteger terminalResponses = new AtomicInteger();

        try {
            ClientRuntimePatchController.CommandTask command =
                    new ClientRuntimePatchController.CommandTask(admission, () -> {
                        commandStarted.countDown();
                        await(sessionEnded);
                        try {
                            admission.requireCurrent();
                        } catch (RuntimeClassPatchException exception) {
                            terminalResponses.incrementAndGet();
                        } finally {
                            commandFinished.countDown();
                        }
                    });

            RuntimeClassPatchException removedFailure =
                    ClientRuntimePatchController.enqueueCommand(worker, command, () -> {
                        await(commandStarted);
                        gate.endSession();
                        sessionEnded.countDown();
                    });

            assertNull(removedFailure);
            assertTrue(commandFinished.await(5, TimeUnit.SECONDS));
            assertEquals(1, terminalResponses.get());
            assertEquals(
                    ClientRuntimePatchController.CommandTask.State.COMPLETED,
                    command.state()
            );
        } finally {
            sessionEnded.countDown();
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for test worker release");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for test worker release", exception);
        }
    }

    private static final class MutableClock {
        private final AtomicLong millis;
        private final AtomicLong nanos;

        private MutableClock(long millis, long nanos) {
            this.millis = new AtomicLong(millis);
            this.nanos = new AtomicLong(nanos);
        }

        private long millis() {
            return this.millis.get();
        }

        private long nanos() {
            return this.nanos.get();
        }
    }
}
