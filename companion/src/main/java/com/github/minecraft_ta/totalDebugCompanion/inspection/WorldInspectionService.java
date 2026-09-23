package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectionResultMessage;
import com.google.gson.JsonParseException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Requests inspections from the connected game for one project and correlates their results. Requests fail when
 * Minecraft is not connected, when it disconnects, or when no answer arrives in time.
 */
public final class WorldInspectionService implements AutoCloseable {
    public static final long TIMEOUT_SECONDS = 15;

    /** Sends one message to the connected game; returns false when it could not be queued. */
    public interface Transport {
        boolean send(InspectRequestMessage message);

        void addResultListener(Consumer<InspectionResultMessage> listener);

        void removeResultListener(Consumer<InspectionResultMessage> listener);
    }

    private final Transport transport;
    private final ProjectScope project;
    private final BooleanSupplier connected;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, CompletableFuture<InspectionResult>> pending = new ConcurrentHashMap<>();
    private final Consumer<InspectionResultMessage> listener = this::accept;
    private final InspectionSnapshots snapshots = new InspectionSnapshots();
    private volatile boolean closed;
    private boolean listening;

    public WorldInspectionService(Transport transport, ProjectScope project, BooleanSupplier connected) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.project = project;
        this.connected = Objects.requireNonNull(connected, "connected");
    }

    /** Subscribes on first use, so creating the service for an editor does not touch the transport. */
    private synchronized void listen() {
        if (!this.listening && !this.closed) {
            this.transport.addResultListener(this.listener);
            this.listening = true;
        }
    }

    public boolean isConnected() {
        return !this.closed && this.connected.getAsBoolean();
    }

    public InspectionSnapshots snapshots() {
        return this.snapshots;
    }

    /** Requests one inspection. {@code flags} are {@link InspectRequestMessage} flags. */
    public CompletableFuture<InspectionResult> request(SubjectRef subject, int flags) {
        Objects.requireNonNull(subject, "subject");
        if (this.closed) {
            return CompletableFuture.failedFuture(new IllegalStateException("The project was closed"));
        }
        if (this.project == null || !this.project.isActive()) {
            return CompletableFuture.failedFuture(new IllegalStateException("No project is open"));
        }
        if (!this.connected.getAsBoolean()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Minecraft is not connected"));
        }
        listen();
        int id = this.nextId.getAndIncrement();
        CompletableFuture<InspectionResult> completion = new CompletableFuture<>();
        this.pending.put(id, completion);
        boolean sent;
        try {
            InspectRequestMessage message = new InspectRequestMessage(id, subject, flags);
            sent = this.project.admit(() -> this.transport.send(message));
        } catch (RuntimeException failure) {
            this.pending.remove(id, completion);
            return CompletableFuture.failedFuture(failure);
        }
        if (!sent) {
            this.pending.remove(id, completion);
            return CompletableFuture.failedFuture(new IllegalStateException("Minecraft disconnected before the request was sent"));
        }
        completion.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).whenComplete((result, failure) -> {
            this.pending.remove(id, completion);
        });
        return completion.handle((result, failure) -> {
            if (failure instanceof TimeoutException) {
                throw new IllegalStateException("Minecraft did not answer within " + TIMEOUT_SECONDS + " seconds", failure);
            }
            if (failure != null) {
                throw failure instanceof RuntimeException runtime ? runtime : new IllegalStateException(failure);
            }
            return result;
        });
    }

    int pendingCount() {
        return this.pending.size();
    }

    private void accept(InspectionResultMessage message) {
        CompletableFuture<InspectionResult> completion = this.pending.remove(message.requestId());
        if (completion == null) {
            return;
        }
        try {
            completion.complete(message.result());
        } catch (JsonParseException invalid) {
            completion.completeExceptionally(new IllegalStateException("Minecraft sent an invalid inspection", invalid));
        }
    }

    public void runtimeDisconnected() {
        failAll(ignored -> true, "Minecraft disconnected before the inspection finished");
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }
        synchronized (this) {
            this.closed = true;
            if (this.listening) {
                this.transport.removeResultListener(this.listener);
                this.listening = false;
            }
        }
        failAll(ignored -> true, "The project was closed");
    }

    private void failAll(Predicate<Integer> matches, String message) {
        for (Map.Entry<Integer, CompletableFuture<InspectionResult>> entry : this.pending.entrySet()) {
            if (matches.test(entry.getKey()) && this.pending.remove(entry.getKey(), entry.getValue())) {
                entry.getValue().completeExceptionally(new IllegalStateException(message));
            }
        }
    }
}
