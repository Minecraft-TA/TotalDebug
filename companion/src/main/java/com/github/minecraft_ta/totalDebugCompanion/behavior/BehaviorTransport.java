package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totalDebugCompanion.CompanionApp;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.scnet.DebugBehaviorRequestMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.DebugBehaviorResultMessage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Correlates server acknowledgements; a timeout never reports a successful install. */
public final class BehaviorTransport implements BehaviorController.Transport, AutoCloseable {
    private final Map<UUID, CompletableFuture<DebugBehaviorResult>> pending = new ConcurrentHashMap<>();
    private boolean closed;

    public BehaviorTransport() {
        CompanionApp.SERVER.getMessageBus().listenAlways(DebugBehaviorResultMessage.class, this, message -> {
            var future = this.pending.remove(message.result().requestId());
            if (future != null) future.complete(message.result());
        });
    }

    @Override
    public synchronized CompletableFuture<DebugBehaviorResult> request(DebugBehaviorRequest request) {
        if (this.closed) return CompletableFuture.failedFuture(new IllegalStateException("Behavior editor is closed"));
        var future = new CompletableFuture<DebugBehaviorResult>();
        this.pending.put(request.requestId(), future);
        future.orTimeout(60, TimeUnit.SECONDS).whenComplete((result, failure) -> this.pending.remove(request.requestId(), future));
        if (!CompanionApp.send(new DebugBehaviorRequestMessage(request))) {
            future.completeExceptionally(new IllegalStateException("Minecraft is disconnected"));
        }
        return future.exceptionallyCompose(failure -> CompletableFuture.failedFuture(
                failure instanceof java.util.concurrent.TimeoutException
                        ? new IllegalStateException(request.action() == DebugBehaviorRequest.Action.PREPARE
                                ? "No server acknowledgement after 60 seconds. Check the Minecraft connection."
                                : "No server acknowledgement after 60 seconds. "
                                + (request.action() == DebugBehaviorRequest.Action.APPLY ? "Apply" : "Bind")
                                + " outcome is unknown; the server may have completed the request.")
                        : failure));
    }

    @Override
    public synchronized void close() {
        this.closed = true;
        CompanionApp.SERVER.getMessageBus().unregister(DebugBehaviorResultMessage.class, this);
        this.pending.values().forEach(future -> future.completeExceptionally(new IllegalStateException("Behavior editor closed")));
        this.pending.clear();
    }
}
