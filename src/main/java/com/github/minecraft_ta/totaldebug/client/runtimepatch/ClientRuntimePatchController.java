package com.github.minecraft_ta.totaldebug.client.runtimepatch;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.client.companion.CompanionAppClient;
import com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch.RuntimeAgentArtifactMessage;
import com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch.RuntimeAgentAttachResultMessage;
import com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch.RuntimePatchCommandMessage;
import com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch.RuntimePatchReadyMessage;
import com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch.RuntimePatchResultMessage;
import com.github.minecraft_ta.totaldebug.runtime.agent.EmbeddedRuntimeAgent;
import com.github.minecraft_ta.totaldebug.runtime.agent.RuntimeInstrumentationBridge;
import com.github.minecraft_ta.totaldebug.runtime.agent.RuntimeInstrumentationCapabilities;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassCaptureProvenance;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassDescriptor;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassFailureCode;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassId;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchException;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchService;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchTransaction;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassSnapshot;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Coordinates agent installation and bounded runtime class operations for the client JVM. */
public final class ClientRuntimePatchController implements AutoCloseable {
    private final CompanionAppClient companion;
    private final EmbeddedRuntimeAgent embeddedAgent;
    private final RuntimePatchRequestGate requestGate = new RuntimePatchRequestGate();
    private final ThreadPoolExecutor worker = createWorker();

    private RuntimeClassPatchService patchService;
    private boolean closed;

    public ClientRuntimePatchController(CompanionAppClient companion) {
        this.companion = Objects.requireNonNull(companion, "companion");
        try {
            this.embeddedAgent = EmbeddedRuntimeAgent.load();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load the embedded TotalDebug runtime agent", exception);
        }
    }

    public void sessionStarted() {
        long sessionEpoch;
        synchronized (this) {
            if (this.closed) {
                return;
            }
            sessionEpoch = this.requestGate.beginSession();
        }

        submitLifecycle(sessionEpoch, () -> {
            boolean installed = ensurePatchServiceFromInstalledAgent(sessionEpoch);
            if (!this.requestGate.isCurrentSession(sessionEpoch)) {
                return;
            }
            this.companion.sendRuntimeAgentArtifact(new RuntimeAgentArtifactMessage(
                    RuntimeInstrumentationBridge.AGENT_PROTOCOL_VERSION,
                    sessionEpoch,
                    ProcessHandle.current().pid(),
                    this.embeddedAgent.sha256(),
                    this.embeddedAgent.jarBytes(),
                    installed
            ));
        });
    }

    public void sessionEnded() {
        this.requestGate.endSession();
        cancelQueuedCommands(this.worker);
    }

    public void acceptAgentAttachResult(RuntimeAgentAttachResultMessage message) {
        Objects.requireNonNull(message, "message");
        long sessionEpoch = message.sessionEpoch();
        if (!this.requestGate.isCurrentSession(sessionEpoch)) {
            TotalDebug.LOGGER.debug("Ignoring runtime agent result for expired session {}", sessionEpoch);
            return;
        }

        submitLifecycle(sessionEpoch, () -> {
            if (!this.embeddedAgent.sha256().equals(message.sha256())) {
                sendReady(sessionEpoch, false, false, false, "Companion returned a different runtime agent hash");
                return;
            }
            if (!message.success()) {
                sendReady(sessionEpoch, false, false, false, message.detail());
                return;
            }

            try {
                RuntimeInstrumentationCapabilities capabilities = installPatchService();
                sendReady(
                        sessionEpoch,
                        true,
                        capabilities.redefineClasses(),
                        capabilities.retransformClasses(),
                        "Runtime class access is available"
                );
            } catch (RuntimeException exception) {
                TotalDebug.LOGGER.error("Companion attached the runtime agent, but its bridge is unavailable", exception);
                sendReady(sessionEpoch, false, false, false, failureDetail(exception));
            }
        });
    }

    public void acceptCommand(RuntimePatchCommandMessage message) {
        Objects.requireNonNull(message, "message");
        RuntimePatchRequestGate.AdmissionResult result = this.requestGate.tryAcquire(
                message.sessionEpoch(),
                message.deadlineEpochMillis()
        );
        if (!result.accepted()) {
            sendResult(failure(message, result.failureCode(), result.detail(), List.of()));
            return;
        }

        RuntimePatchRequestGate.Admission admission = result.admission();
        CommandTask commandTask = new CommandTask(admission, () -> execute(message, admission));
        try {
            RuntimeClassPatchException removedFailure = enqueueCommand(this.worker, commandTask);
            if (removedFailure != null) {
                sendResult(failure(
                        message,
                        removedFailure.code(),
                        failureDetail(removedFailure),
                        List.of()
                ));
            }
        } catch (RejectedExecutionException exception) {
            commandTask.cancel();
            sendResult(failure(
                    message,
                    RuntimeClassFailureCode.BUSY,
                    "Runtime class worker cannot accept another operation",
                    List.of()
            ));
        }
    }

    private boolean ensurePatchServiceFromInstalledAgent(long sessionEpoch) {
        if (this.patchService != null) {
            sendReady(sessionEpoch, true, true, true, "Runtime class access is available");
            return true;
        }
        try {
            RuntimeInstrumentationCapabilities capabilities = installPatchService();
            sendReady(
                    sessionEpoch,
                    true,
                    capabilities.redefineClasses(),
                    capabilities.retransformClasses(),
                    "Runtime class access is available"
            );
            return true;
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    private RuntimeInstrumentationCapabilities installPatchService() {
        RuntimeInstrumentationCapabilities capabilities = RuntimeInstrumentationBridge.connect(this.embeddedAgent);
        if (this.patchService == null) {
            this.patchService = new RuntimeClassPatchService(capabilities.instrumentation());
        }
        return capabilities;
    }

    private void execute(RuntimePatchCommandMessage message, RuntimePatchRequestGate.Admission admission) {
        try {
            admission.requireCurrent();
            RuntimeClassPatchService service = this.patchService;
            if (service == null) {
                throw new RuntimeClassPatchException(
                        RuntimeClassFailureCode.AGENT_UNAVAILABLE,
                        "The runtime agent is not installed"
                );
            }
            RuntimePatchResultMessage result = switch (message.operation()) {
                case RuntimePatchCommandMessage.READ_CURRENT -> readCurrent(service, message, admission);
                case RuntimePatchCommandMessage.APPLY -> apply(service, message, admission);
                case RuntimePatchCommandMessage.ROLLBACK -> rollback(service, message, admission);
                default -> throw new IllegalArgumentException(
                        "Unknown runtime class operation " + message.operation()
                );
            };
            sendResult(result);
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.warn("Runtime class request {} failed", message.requestId(), exception);
            sendResult(failure(message, failureCode(exception), failureDetail(exception), List.of()));
        }
    }

    private RuntimePatchResultMessage readCurrent(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message,
            RuntimePatchRequestGate.Admission admission
    ) {
        RuntimeClassId classId;
        if (message.classId().isBlank()) {
            List<RuntimeClassDescriptor> matches = service.findLoadedClasses(message.binaryName());
            if (matches.isEmpty()) {
                throw new RuntimeClassPatchException(
                        RuntimeClassFailureCode.NOT_LOADED,
                        "No loaded class is named " + message.binaryName()
                );
            }
            if (matches.size() > 1) {
                return failure(
                        message,
                        RuntimeClassFailureCode.AMBIGUOUS_CLASSLOADER,
                        "Multiple classloaders define " + message.binaryName(),
                        matches
                );
            }
            classId = matches.getFirst().id();
        } else {
            classId = parseClassId(message.classId());
        }

        RuntimeClassSnapshot snapshot = service.readCurrent(classId, admission::requireCurrent);
        return success(
                message,
                snapshot,
                0,
                "",
                "",
                snapshot.bytecode(),
                "Read the current managed runtime class snapshot"
        );
    }

    private RuntimePatchResultMessage apply(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message,
            RuntimePatchRequestGate.Admission admission
    ) {
        RuntimeClassId classId = parseClassId(message.classId());
        RuntimeClassPatchTransaction transaction = service.replace(
                classId,
                message.expectedRevision(),
                message.expectedHash(),
                message.replacementBytes(),
                admission::requireCurrent
        );
        RuntimeClassSnapshot snapshot = service.readCurrent(classId);
        return success(
                message,
                snapshot,
                transaction.beforeRevision(),
                transaction.beforeSha256(),
                transaction.id().toString(),
                new byte[0],
                "Applied runtime class patch"
        );
    }

    private RuntimePatchResultMessage rollback(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message,
            RuntimePatchRequestGate.Admission admission
    ) {
        RuntimeClassPatchTransaction transaction = service.rollback(
                UUID.fromString(message.transactionId()),
                admission::requireCurrent
        );
        RuntimeClassSnapshot snapshot = service.readCurrent(transaction.classId());
        return success(
                message,
                snapshot,
                transaction.afterRevision(),
                transaction.afterSha256(),
                transaction.id().toString(),
                new byte[0],
                "Rolled back runtime class patch"
        );
    }

    private static RuntimeClassId parseClassId(String value) {
        try {
            return new RuntimeClassId(UUID.fromString(value));
        } catch (IllegalArgumentException exception) {
            throw new RuntimeClassPatchException(
                    RuntimeClassFailureCode.INVALID_REQUEST,
                    "Invalid runtime class ID " + value,
                    exception
            );
        }
    }

    private static RuntimePatchResultMessage success(
            RuntimePatchCommandMessage request,
            RuntimeClassSnapshot snapshot,
            long previousRevision,
            String previousHash,
            String transactionId,
            byte[] classBytes,
            String detail
    ) {
        return new RuntimePatchResultMessage(
                request.requestId(),
                request.operation(),
                request.sessionEpoch(),
                true,
                RuntimeClassFailureCode.NONE,
                detail,
                snapshot.descriptor(),
                List.of(),
                snapshot.revision(),
                previousRevision,
                snapshot.provenance(),
                snapshot.sha256(),
                previousHash,
                transactionId,
                classBytes
        );
    }

    private static RuntimePatchResultMessage failure(
            RuntimePatchCommandMessage request,
            RuntimeClassFailureCode failureCode,
            String detail,
            List<RuntimeClassDescriptor> candidates
    ) {
        return new RuntimePatchResultMessage(
                request.requestId(),
                request.operation(),
                request.sessionEpoch(),
                false,
                failureCode,
                detail,
                null,
                candidates,
                0,
                0,
                RuntimeClassCaptureProvenance.NONE,
                "",
                "",
                request.transactionId(),
                new byte[0]
        );
    }

    private static RuntimeClassFailureCode failureCode(Throwable failure) {
        if (failure instanceof RuntimeClassPatchException patchException) {
            return patchException.code();
        }
        if (failure instanceof IllegalArgumentException) {
            return RuntimeClassFailureCode.INVALID_REQUEST;
        }
        return RuntimeClassFailureCode.INTERNAL_FAILURE;
    }

    private static String failureDetail(Throwable failure) {
        String detail = failure.getMessage();
        return detail == null || detail.isBlank() ? failure.getClass().getSimpleName() : detail;
    }

    private void sendReady(
            long sessionEpoch,
            boolean available,
            boolean redefine,
            boolean retransform,
            String detail
    ) {
        if (!this.requestGate.isCurrentSession(sessionEpoch)) {
            return;
        }
        this.companion.sendRuntimePatchReady(new RuntimePatchReadyMessage(
                sessionEpoch,
                available,
                available && retransform,
                this.embeddedAgent.sha256(),
                redefine,
                retransform,
                detail
        ));
    }

    private void sendResult(RuntimePatchResultMessage result) {
        try {
            this.companion.sendRuntimePatchResult(result);
        } catch (IllegalStateException exception) {
            TotalDebug.LOGGER.debug("Runtime class result could not be delivered", exception);
        }
    }

    private void submitLifecycle(long sessionEpoch, Runnable operation) {
        try {
            this.worker.execute(() -> {
                if (this.requestGate.isCurrentSession(sessionEpoch)) {
                    operation.run();
                }
            });
        } catch (RejectedExecutionException exception) {
            if (this.requestGate.isCurrentSession(sessionEpoch)) {
                this.requestGate.endSession();
            }
            TotalDebug.LOGGER.error("Runtime class lifecycle worker is full", exception);
        }
    }

    static ThreadPoolExecutor createWorker() {
        return new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1),
                runnable -> {
                    Thread thread = new Thread(runnable, "TotalDebug runtime class operations");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    static void cancelQueuedCommands(ThreadPoolExecutor worker) {
        for (Runnable queued : worker.getQueue()) {
            if (queued instanceof CommandTask commandTask && worker.remove(queued)) {
                commandTask.cancel();
            }
        }
    }

    static RuntimeClassPatchException enqueueCommand(
            ThreadPoolExecutor worker,
            CommandTask commandTask
    ) {
        return enqueueCommand(worker, commandTask, () -> { });
    }

    static RuntimeClassPatchException enqueueCommand(
            ThreadPoolExecutor worker,
            CommandTask commandTask,
            Runnable afterEnqueue
    ) {
        worker.execute(commandTask);
        afterEnqueue.run();
        try {
            commandTask.admission.requireCurrent();
            return null;
        } catch (RuntimeClassPatchException exception) {
            if (worker.remove(commandTask)) {
                commandTask.cancel();
            }
            return commandTask.state() == CommandTask.State.CANCELED ? exception : null;
        }
    }

    static final class CommandTask implements Runnable {
        private final RuntimePatchRequestGate.Admission admission;
        private final Runnable operation;
        private final AtomicReference<State> state = new AtomicReference<>(State.QUEUED);

        CommandTask(
                RuntimePatchRequestGate.Admission admission,
                Runnable operation
        ) {
            this.admission = admission;
            this.operation = operation;
        }

        @Override
        public void run() {
            if (!this.state.compareAndSet(State.QUEUED, State.RUNNING)) {
                return;
            }
            try (this.admission) {
                this.operation.run();
            } finally {
                this.state.set(State.COMPLETED);
            }
        }

        private boolean cancel() {
            if (!this.state.compareAndSet(State.QUEUED, State.CANCELED)) {
                return false;
            }
            this.admission.close();
            return true;
        }

        State state() {
            return this.state.get();
        }

        enum State {
            QUEUED,
            RUNNING,
            CANCELED,
            COMPLETED
        }
    }

    @Override
    public void close() {
        RuntimeClassPatchService service;
        synchronized (this) {
            if (this.closed) {
                return;
            }
            this.closed = true;
            this.requestGate.endSession();
            service = this.patchService;
            this.patchService = null;
            this.worker.shutdownNow();
        }
        if (service != null) {
            service.close();
        }
    }
}
