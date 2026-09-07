package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest.Action.*;

/** Coordinates explicit installs separately from ordered source saves. Call UI methods on the EDT. */
public final class BehaviorController {
    @FunctionalInterface
    public interface Compiler {
        CompletableFuture<Compiled> compile(BehaviorDocument document);
    }

    public record Compiled(String bundle, String inventoryId) { }

    @FunctionalInterface
    public interface Transport {
        CompletableFuture<DebugBehaviorResult> request(DebugBehaviorRequest request);
    }

    public record Status(boolean busy, boolean failure, String message) { }

    private final Path path;
    private final Compiler compiler;
    private final Transport transport;
    private final Executor worker;
    private final Executor ui;
    private final Consumer<Status> listener;
    private CompletableFuture<Void> saveTail = CompletableFuture.completedFuture(null);
    private volatile BehaviorDocument saved;
    private volatile boolean busy;

    public BehaviorController(Path path, BehaviorDocument saved, Compiler compiler, Transport transport,
                              Executor worker, Executor ui, Consumer<Status> listener) {
        this.path = path;
        this.saved = saved;
        this.compiler = compiler;
        this.transport = transport;
        this.worker = worker;
        this.ui = ui;
        this.listener = listener;
    }

    public CompletableFuture<Void> save(BehaviorDocument document) {
        this.saveTail = this.saveTail.handle((ignored, failure) -> null).thenRunAsync(() -> {
            try {
                document.save(this.path);
                this.saved = document;
            } catch (Exception exception) {
                throw new CompletionException(exception);
            }
        }, this.worker);
        return this.saveTail;
    }

    public boolean isSaved(BehaviorDocument document) {
        return this.saveTail.isDone() && !this.saveTail.isCompletedExceptionally() && this.saved.equals(document);
    }

    public void apply(BehaviorDocument document) {
        if (this.busy) return;
        this.busy = true;
        publish(false, "Preparing Apply...");
        var prepared = request(new DebugBehaviorRequest(UUID.randomUUID(), PREPARE, document.id(), null, null, null));
        prepared.thenCombine(save(document), (result, ignored) -> result)
                .thenCompose(preparation -> {
                    publish(false, "Compiling...");
                    return this.compiler.compile(document).thenCompose(compiled -> {
                        publish(false, "Installing behavior...");
                        var definition = new DebugBehaviorDefinition(document.id(), document.entryClass(),
                                document.kind(), document.source(), document.entryClass(), compiled.bundle(), preparation.runtimeIdentity());
                        return request(new DebugBehaviorRequest(UUID.randomUUID(), APPLY, document.id(), definition,
                                preparation.worldSessionId(), compiled.inventoryId()));
                    });
                }).whenCompleteAsync((result, failure) -> finish(result, failure), this.ui);
    }

    public void bind(BehaviorDocument document, boolean targetedBlock) {
        if (this.busy) return;
        this.busy = true;
        publish(false, "Binding behavior...");
        request(new DebugBehaviorRequest(UUID.randomUUID(), PREPARE, document.id(), null, null, null))
                .thenCompose(prepared -> request(new DebugBehaviorRequest(UUID.randomUUID(),
                        targetedBlock ? BIND_TARGETED_BLOCK : BIND_HELD, document.id(), null,
                        prepared.worldSessionId(), null)))
                .whenCompleteAsync(this::finish, this.ui);
    }

    private CompletableFuture<DebugBehaviorResult> request(DebugBehaviorRequest request) {
        try {
            return this.transport.request(request).thenApply(result -> {
                if (!result.success()) throw new CompletionException(new IllegalStateException(result.message()));
                return result;
            });
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }

    private void finish(DebugBehaviorResult result, Throwable failure) {
        this.busy = false;
        if (failure == null) {
            publish(false, result.message());
        } else {
            while (failure instanceof CompletionException && failure.getCause() != null) failure = failure.getCause();
            publish(true, failure.getMessage() == null ? failure.toString() : failure.getMessage());
        }
    }

    private void publish(boolean failure, String message) {
        boolean operationBusy = this.busy;
        this.ui.execute(() -> this.listener.accept(new Status(operationBusy, failure, message)));
    }
}
