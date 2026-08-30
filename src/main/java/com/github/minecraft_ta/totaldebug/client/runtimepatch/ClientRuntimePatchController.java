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
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassDescriptor;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassId;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchService;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassPatchTransaction;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassSnapshot;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Coordinates agent installation and serialized runtime class patch operations for the client JVM. */
public final class ClientRuntimePatchController implements AutoCloseable {
    private final CompanionAppClient companion;
    private final EmbeddedRuntimeAgent embeddedAgent;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TotalDebug runtime class patches");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<RuntimeClassId, RuntimeClassDescriptor> descriptors = new HashMap<>();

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
        submit(() -> {
            boolean installed = ensurePatchServiceFromInstalledAgent();
            this.companion.sendRuntimeAgentArtifact(new RuntimeAgentArtifactMessage(
                    RuntimeInstrumentationBridge.AGENT_PROTOCOL_VERSION,
                    ProcessHandle.current().pid(),
                    this.embeddedAgent.sha256(),
                    this.embeddedAgent.jarBytes(),
                    installed
            ));
        });
    }

    public void acceptAgentAttachResult(RuntimeAgentAttachResultMessage message) {
        Objects.requireNonNull(message, "message");
        submit(() -> {
            if (!this.embeddedAgent.sha256().equals(message.sha256())) {
                sendReady(false, false, false, "Companion returned a different runtime agent hash");
                return;
            }
            if (!message.success()) {
                sendReady(false, false, false, message.detail());
                return;
            }

            try {
                RuntimeInstrumentationCapabilities capabilities = installPatchService();
                sendReady(
                        true,
                        capabilities.redefineClasses(),
                        capabilities.retransformClasses(),
                        "Runtime class patching is available"
                );
            } catch (RuntimeException exception) {
                TotalDebug.LOGGER.error("Companion attached the runtime agent, but its bridge is unavailable", exception);
                sendReady(false, false, false, failureDetail(exception));
            }
        });
    }

    public void acceptCommand(RuntimePatchCommandMessage message) {
        Objects.requireNonNull(message, "message");
        submit(() -> execute(message));
    }

    private boolean ensurePatchServiceFromInstalledAgent() {
        if (this.patchService != null) {
            sendReady(true, true, true, "Runtime class patching is available");
            return true;
        }
        try {
            RuntimeInstrumentationCapabilities capabilities = installPatchService();
            sendReady(
                    true,
                    capabilities.redefineClasses(),
                    capabilities.retransformClasses(),
                    "Runtime class patching is available"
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

    private void execute(RuntimePatchCommandMessage message) {
        try {
            RuntimeClassPatchService service = this.patchService;
            if (service == null) {
                throw new IllegalStateException("The runtime agent is not installed");
            }
            RuntimePatchResultMessage result = switch (message.operation()) {
                case RuntimePatchCommandMessage.CAPTURE -> capture(service, message);
                case RuntimePatchCommandMessage.APPLY -> apply(service, message);
                case RuntimePatchCommandMessage.ROLLBACK -> rollback(service, message);
                default -> throw new IllegalArgumentException("Unknown runtime patch operation " + message.operation());
            };
            this.companion.sendRuntimePatchResult(result);
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.warn("Runtime class patch request {} failed", message.requestId(), exception);
            this.companion.sendRuntimePatchResult(failure(message, exception));
        }
    }

    private RuntimePatchResultMessage capture(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message
    ) {
        RuntimeClassId classId;
        if (message.classId().isBlank()) {
            List<RuntimeClassDescriptor> matches = service.findLoadedClasses(message.binaryName());
            if (matches.isEmpty()) {
                throw new IllegalArgumentException("No loaded class is named " + message.binaryName());
            }
            if (matches.size() > 1) {
                String choices = matches.stream()
                        .map(descriptor -> descriptor.id().value() + " (" + loaderDisplay(descriptor) + ")")
                        .reduce((left, right) -> left + ", " + right)
                        .orElse("");
                throw new IllegalArgumentException(
                        "Multiple classloaders define " + message.binaryName() + "; retry with class_id: " + choices
                );
            }
            classId = matches.getFirst().id();
        } else {
            classId = parseClassId(message.classId());
        }

        RuntimeClassSnapshot snapshot = service.capture(classId);
        RuntimeClassDescriptor descriptor = snapshot.descriptor();
        this.descriptors.put(descriptor.id(), descriptor);
        return success(
                message,
                descriptor,
                snapshot.sha256(),
                "",
                "",
                snapshot.bytecode(),
                "Captured the currently executing class bytes"
        );
    }

    private RuntimePatchResultMessage apply(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message
    ) {
        RuntimeClassId classId = parseClassId(message.classId());
        RuntimeClassPatchTransaction transaction = service.replace(
                classId,
                message.expectedHash(),
                message.replacementBytes()
        );
        return success(
                message,
                this.descriptors.get(classId),
                transaction.afterSha256(),
                transaction.beforeSha256(),
                transaction.id().toString(),
                new byte[0],
                "Applied runtime class patch"
        );
    }

    private RuntimePatchResultMessage rollback(
            RuntimeClassPatchService service,
            RuntimePatchCommandMessage message
    ) {
        RuntimeClassPatchTransaction transaction = service.rollback(UUID.fromString(message.transactionId()));
        return success(
                message,
                this.descriptors.get(transaction.classId()),
                transaction.beforeSha256(),
                transaction.afterSha256(),
                transaction.id().toString(),
                new byte[0],
                "Rolled back runtime class patch"
        );
    }

    private static RuntimeClassId parseClassId(String value) {
        return new RuntimeClassId(UUID.fromString(value));
    }

    private static RuntimePatchResultMessage success(
            RuntimePatchCommandMessage request,
            RuntimeClassDescriptor descriptor,
            String currentHash,
            String previousHash,
            String transactionId,
            byte[] classBytes,
            String detail
    ) {
        String classId = descriptor == null ? request.classId() : descriptor.id().value().toString();
        return new RuntimePatchResultMessage(
                request.requestId(),
                request.operation(),
                true,
                detail,
                classId,
                descriptor == null ? "" : descriptor.binaryName(),
                descriptor == null ? "" : loaderDisplay(descriptor),
                descriptor == null ? "" : Objects.requireNonNullElse(descriptor.moduleName(), ""),
                descriptor == null ? "" : Objects.requireNonNullElse(descriptor.codeSource(), ""),
                currentHash,
                previousHash,
                transactionId,
                classBytes
        );
    }

    private static RuntimePatchResultMessage failure(RuntimePatchCommandMessage request, RuntimeException exception) {
        return new RuntimePatchResultMessage(
                request.requestId(),
                request.operation(),
                false,
                failureDetail(exception),
                request.classId(),
                request.binaryName(),
                "",
                "",
                "",
                "",
                "",
                request.transactionId(),
                new byte[0]
        );
    }

    private static String loaderDisplay(RuntimeClassDescriptor descriptor) {
        return descriptor.classLoaderName() + "@" + Integer.toHexString(descriptor.classLoaderIdentityHash());
    }

    private static String failureDetail(Throwable failure) {
        String detail = failure.getMessage();
        return detail == null || detail.isBlank() ? failure.getClass().getSimpleName() : detail;
    }

    private void sendReady(boolean available, boolean redefine, boolean retransform, String detail) {
        this.companion.sendRuntimePatchReady(new RuntimePatchReadyMessage(
                available,
                this.embeddedAgent.sha256(),
                redefine,
                retransform,
                detail
        ));
    }

    private void submit(Runnable operation) {
        synchronized (this) {
            if (this.closed) {
                return;
            }
            this.worker.execute(operation);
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
            service = this.patchService;
            this.patchService = null;
            this.worker.shutdownNow();
        }
        if (service != null) {
            service.close();
        }
    }
}
