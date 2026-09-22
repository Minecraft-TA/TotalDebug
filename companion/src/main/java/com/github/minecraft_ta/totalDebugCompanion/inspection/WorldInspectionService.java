package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Application-owned request correlation, independent of windows and the class index. */
public final class WorldInspectionService implements AutoCloseable {
    private record Pending(
            ProjectScope scope, BlockTarget target, CompletableFuture<InspectionResult> future) {}

    private final Supplier<ProjectScope> project;
    private final Predicate<InspectionRequest> send;
    private final Map<String, Pending> pending = new HashMap<>();
    private boolean closed;

    public WorldInspectionService(
            Supplier<ProjectScope> project, Predicate<InspectionRequest> send) {
        this.project = project;
        this.send = send;
    }

    public CompletableFuture<InspectionResult> request(BlockTarget target) {
        ProjectScope scope = project.get();
        if (scope == null)
            return CompletableFuture.failedFuture(
                    new IllegalStateException("No Minecraft project is selected"));
        try {
            return scope.admit(
                    () -> {
                        String id = UUID.randomUUID().toString();
                        var future = new CompletableFuture<InspectionResult>();
                        synchronized (this) {
                            if (closed || pending.size() >= 4)
                                return CompletableFuture.<InspectionResult>failedFuture(
                                        new IllegalStateException(
                                                "Inspection is unavailable or busy"));
                            pending.put(id, new Pending(scope, target, future));
                        }
                        future.orTimeout(8, TimeUnit.SECONDS)
                                .whenComplete(
                                        (result, failure) -> {
                                            synchronized (this) {
                                                pending.remove(id);
                                            }
                                        });
                        try {
                            if (!send.test(new InspectionRequest(id, target)))
                                future.completeExceptionally(
                                        new IllegalStateException("Minecraft is not connected"));
                        } catch (RuntimeException failure) {
                            future.completeExceptionally(failure);
                        }
                        return future;
                    });
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    public void received(InspectionResult result) {
        Pending request;
        synchronized (this) {
            request = pending.remove(result.id());
        }
        if (request == null) return;
        if (request.scope() != project.get() || !request.scope().isActive())
            request.future()
                    .completeExceptionally(
                            new IllegalStateException("The selected project changed"));
        else if (result.capture() != null && !request.target().equals(result.capture().target()))
            request.future()
                    .completeExceptionally(
                            new IllegalStateException("Inspection returned a different target"));
        else request.future().complete(result);
    }

    public void disconnected() {
        Pending[] requests;
        synchronized (this) {
            requests = pending.values().toArray(Pending[]::new);
            pending.clear();
        }
        for (var request : requests)
            request.future()
                    .completeExceptionally(new IllegalStateException("Minecraft disconnected"));
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
        }
        disconnected();
    }
}
