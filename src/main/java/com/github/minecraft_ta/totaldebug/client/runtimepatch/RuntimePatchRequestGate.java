package com.github.minecraft_ta.totaldebug.client.runtimepatch;

import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassFailureCode;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchException;

import java.util.Objects;
import java.util.function.LongSupplier;

/** Admits at most one command and keeps its session and deadline valid until JVM mutation. */
final class RuntimePatchRequestGate {
    private final LongSupplier wallClockMillis;
    private final LongSupplier monotonicNanos;

    private long lastSessionEpoch;
    private long activeSessionEpoch;
    private Admission inFlight;

    RuntimePatchRequestGate() {
        this(System::currentTimeMillis, System::nanoTime);
    }

    RuntimePatchRequestGate(LongSupplier wallClockMillis, LongSupplier monotonicNanos) {
        this.wallClockMillis = Objects.requireNonNull(wallClockMillis, "wallClockMillis");
        this.monotonicNanos = Objects.requireNonNull(monotonicNanos, "monotonicNanos");
    }

    synchronized long beginSession() {
        if (this.lastSessionEpoch == Long.MAX_VALUE) {
            throw new IllegalStateException("Runtime patch session epoch is exhausted");
        }
        this.activeSessionEpoch = ++this.lastSessionEpoch;
        return this.activeSessionEpoch;
    }

    synchronized void endSession() {
        this.activeSessionEpoch = 0;
    }

    synchronized boolean isCurrentSession(long sessionEpoch) {
        return sessionEpoch != 0 && sessionEpoch == this.activeSessionEpoch;
    }

    synchronized AdmissionResult tryAcquire(long sessionEpoch, long deadlineEpochMillis) {
        if (!isCurrentSession(sessionEpoch)) {
            return AdmissionResult.rejected(
                    RuntimeClassFailureCode.SESSION_EXPIRED,
                    "Runtime patch request belongs to an expired session epoch"
            );
        }

        long nowMillis = this.wallClockMillis.getAsLong();
        if (deadlineEpochMillis <= nowMillis) {
            return AdmissionResult.rejected(
                    RuntimeClassFailureCode.DEADLINE_EXCEEDED,
                    "Runtime patch request deadline has expired"
            );
        }
        long remainingMillis = deadlineEpochMillis - nowMillis;
        if (this.inFlight != null) {
            return AdmissionResult.rejected(
                    RuntimeClassFailureCode.BUSY,
                    "Another runtime patch request is already in flight"
            );
        }

        long remainingNanos = saturatingMillisToNanos(remainingMillis);
        long deadlineNanos = saturatingAdd(this.monotonicNanos.getAsLong(), remainingNanos);
        Admission admission = new Admission(this, sessionEpoch, deadlineNanos);
        this.inFlight = admission;
        return AdmissionResult.accepted(admission);
    }

    private synchronized void requireCurrent(Admission admission) {
        if (this.inFlight != admission || !isCurrentSession(admission.sessionEpoch)) {
            throw new RuntimeClassPatchException(
                    RuntimeClassFailureCode.SESSION_EXPIRED,
                    "Runtime patch request session ended before the operation could execute"
            );
        }
        if (this.monotonicNanos.getAsLong() >= admission.deadlineNanos) {
            throw new RuntimeClassPatchException(
                    RuntimeClassFailureCode.DEADLINE_EXCEEDED,
                    "Runtime patch request deadline expired before the operation could execute"
            );
        }
    }

    private synchronized void complete(Admission admission) {
        if (this.inFlight == admission) {
            this.inFlight = null;
        }
    }

    private static long saturatingMillisToNanos(long millis) {
        if (millis >= Long.MAX_VALUE / 1_000_000L) {
            return Long.MAX_VALUE;
        }
        return millis * 1_000_000L;
    }

    private static long saturatingAdd(long left, long right) {
        if (right > 0 && left > Long.MAX_VALUE - right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    static final class Admission implements AutoCloseable {
        private final RuntimePatchRequestGate owner;
        private final long sessionEpoch;
        private final long deadlineNanos;
        private boolean closed;

        private Admission(RuntimePatchRequestGate owner, long sessionEpoch, long deadlineNanos) {
            this.owner = owner;
            this.sessionEpoch = sessionEpoch;
            this.deadlineNanos = deadlineNanos;
        }

        void requireCurrent() {
            this.owner.requireCurrent(this);
        }

        @Override
        public void close() {
            if (!this.closed) {
                this.closed = true;
                this.owner.complete(this);
            }
        }
    }

    record AdmissionResult(
            Admission admission,
            RuntimeClassFailureCode failureCode,
            String detail
    ) {
        AdmissionResult {
            Objects.requireNonNull(failureCode, "failureCode");
            Objects.requireNonNull(detail, "detail");
            boolean accepted = admission != null;
            if (accepted != (failureCode == RuntimeClassFailureCode.NONE)) {
                throw new IllegalArgumentException("Admission result must be either accepted or rejected");
            }
        }

        static AdmissionResult accepted(Admission admission) {
            return new AdmissionResult(
                    Objects.requireNonNull(admission, "admission"),
                    RuntimeClassFailureCode.NONE,
                    ""
            );
        }

        static AdmissionResult rejected(RuntimeClassFailureCode failureCode, String detail) {
            if (failureCode == RuntimeClassFailureCode.NONE) {
                throw new IllegalArgumentException("Rejected admission requires a failure code");
            }
            return new AdmissionResult(null, failureCode, detail);
        }

        boolean accepted() {
            return this.admission != null;
        }
    }
}
