package com.github.minecraft_ta.totaldebug.client.behavior;

import com.github.minecraft_ta.totaldebug.client.companion.CompanionAppClient;
import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.network.DebugBehaviorRequestPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedDebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.scnet.DebugBehaviorRequestMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Relays authenticated behavior operations to the connected logical server. */
public final class ClientDebugBehaviorService implements AutoCloseable {
    private final Consumer<DebugBehaviorResult> results;
    private final Consumer<Runnable> dispatch;
    private final Supplier<String> unavailableReason;
    private final Consumer<DebugBehaviorRequestPayload> send;
    private final Map<UUID, Object> pending = new HashMap<>();
    private final Set<UUID> queued = new HashSet<>();
    private long generation;

    public ClientDebugBehaviorService(CompanionAppClient companion) {
        this(companion::sendDebugBehaviorResult, task -> Minecraft.getInstance().execute(task),
                ClientDebugBehaviorService::serverUnavailableReason, PacketDistributor::sendToServer);
    }

    ClientDebugBehaviorService(Consumer<DebugBehaviorResult> results, Consumer<Runnable> dispatch,
                               Supplier<String> unavailableReason, Consumer<DebugBehaviorRequestPayload> send) {
        this.results = results;
        this.dispatch = dispatch;
        this.unavailableReason = unavailableReason;
        this.send = send;
    }

    public synchronized void handleRequest(DebugBehaviorRequestMessage message) {
        UUID requestId = message.request().requestId();
        if (this.pending.containsKey(requestId) || this.queued.contains(requestId)) return;
        if (this.pending.size() + this.queued.size() >= 16) {
            fail(requestId, "Too many pending behavior requests");
            return;
        }
        this.queued.add(requestId);
        long session = this.generation;
        this.dispatch.accept(() -> {
            synchronized (this) {
                if (session == this.generation) {
                    this.queued.remove(requestId);
                    sendRequest(message.request());
                }
            }
        });
    }

    private synchronized void sendRequest(DebugBehaviorRequest request) {
        String reason = this.unavailableReason.get();
        if (!reason.isEmpty()) { fail(request.requestId(), reason); return; }
        Object token = new Object();
        this.pending.put(request.requestId(), token);
        long session = this.generation;
        try {
            for (DebugBehaviorRequestPayload chunk : DebugBehaviorRequestPayload.fragment(request)) this.send.accept(chunk);
            CompletableFuture.delayedExecutor(45, TimeUnit.SECONDS).execute(() -> this.dispatch.accept(() -> {
                synchronized (this) {
                    if (session == this.generation && this.pending.remove(request.requestId(), token)) {
                        fail(request.requestId(), "Server behavior request timed out");
                    }
                }
            }));
        } catch (RuntimeException exception) {
            this.pending.remove(request.requestId());
            fail(request.requestId(), "Unable to send behavior request: " + exception.getMessage());
        }
    }

    public synchronized void handleForwardedPayload(ForwardedCompanionPayload payload) {
        try {
            DebugBehaviorResult result = ForwardedDebugBehaviorResult.decode(payload);
            if (this.pending.remove(result.requestId()) != null) this.results.accept(result);
        } catch (IllegalArgumentException exception) {
            TotalDebug.LOGGER.warn("Discarding an invalid forwarded behavior result", exception);
        }
    }

    public synchronized void onServerDisconnect() {
        this.generation++;
        for (UUID requestId : this.pending.keySet()) fail(requestId, "Disconnected from the server during the behavior request");
        for (UUID requestId : this.queued) fail(requestId, "Disconnected from the server before the behavior request was sent");
        this.pending.clear();
        this.queued.clear();
    }

    @Override public synchronized void close() { this.generation++; this.pending.clear(); this.queued.clear(); }

    private void fail(UUID requestId, String reason) {
        this.results.accept(new DebugBehaviorResult(requestId, false,
                reason.substring(0, Math.min(reason.length(), 16_384)), ""));
    }

    private static String serverUnavailableReason() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return "Join a world to apply or bind debug behaviors";
        if (!connection.hasChannel(DebugBehaviorRequestPayload.TYPE)
                || !connection.hasChannel(ForwardedCompanionPayload.TYPE)) {
            return "The current server does not support TotalDebug behaviors";
        }
        return "";
    }
}
