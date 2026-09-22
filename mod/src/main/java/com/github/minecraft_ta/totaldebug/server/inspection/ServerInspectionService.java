package com.github.minecraft_ta.totaldebug.server.inspection;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.inspection.InspectionService;
import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedInspectionResult;
import com.github.minecraft_ta.totaldebug.network.InspectServerPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import com.github.minecraft_ta.totaldebug.tick.TickDomain;
import com.github.minecraft_ta.totaldebug.tick.TickPhase;
import com.github.minecraft_ta.totaldebug.tick.TickTaskScheduler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Answers inspection requests from players. Requests are admitted on the server thread, built at the end of a
 * server tick so they see a consistent state, then encoded and compressed off the server thread.
 */
public final class ServerInspectionService {
    static final int MAX_PENDING_PER_PLAYER = 4;
    static final int MAX_PENDING_TOTAL = 32;
    private static final int MAX_PENDING_ENCODINGS = 8;

    private final TickTaskScheduler tickTasks;
    private final InspectionService inspections;
    private final Map<UUID, Integer> pending = new HashMap<>();
    private final ExecutorService encoder = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(MAX_PENDING_ENCODINGS), runnable -> {
        Thread thread = new Thread(runnable, "TotalDebug inspection encoder");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.AbortPolicy());
    private int pendingTotal;

    public ServerInspectionService(TickTaskScheduler tickTasks) {
        this(tickTasks, InspectionService.vanilla());
    }

    ServerInspectionService(TickTaskScheduler tickTasks, InspectionService inspections) {
        this.tickTasks = Objects.requireNonNull(tickTasks, "tickTasks");
        this.inspections = Objects.requireNonNull(inspections, "inspections");
    }

    /** Called on the server thread by the payload handler. */
    public void request(ServerPlayer player, InspectServerPayload payload) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(payload, "payload");
        MinecraftServer server = Objects.requireNonNull(player.getServer(), "player server");
        SubjectRef subject;
        try {
            subject = SubjectRef.parse(payload.subject());
        } catch (IllegalArgumentException exception) {
            send(server, player, payload.transportId(), InspectionResult.of(InspectionResult.Status.FAILED,
                    "Invalid subject: " + exception.getMessage()));
            return;
        }
        InspectionPolicy policy = new InspectionPolicy(TotalDebugConfig.SERVER.enableInspection.get(),
                TotalDebugConfig.SERVER.inspectionOnlyForOp.get());
        InspectionPolicy.Decision decision = policy.evaluate(
                server.isSingleplayerOwner(player.getGameProfile()),
                player.hasPermissions(server.getOperatorUserPermissionLevel()));
        if (!decision.allowed()) {
            send(server, player, payload.transportId(),
                    InspectionResult.of(InspectionResult.Status.DENIED, decision.rejectionReason()));
            return;
        }
        if (!admit(player.getUUID())) {
            send(server, player, payload.transportId(), InspectionResult.of(InspectionResult.Status.BUSY,
                    "Too many inspections are pending. Try again shortly."));
            return;
        }
        boolean includeRaw = (payload.flags() & InspectRequestMessage.INCLUDE_RAW) != 0;
        boolean probeTransfers = TotalDebugConfig.SERVER.probeTransfers.get();
        this.tickTasks.submit(TickDomain.SERVER, TickPhase.POST, () -> {
            try {
                if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
                    return;
                }
                InspectionResult result = this.inspections.inspect(subject, new ServerWorldAccess(server, player),
                        new InspectionService.Options(Capture.Side.SERVER, Capture.Authority.AUTHORITATIVE,
                                includeRaw, probeTransfers));
                send(server, player, payload.transportId(), result);
            } finally {
                release(player.getUUID());
            }
        });
    }

    public synchronized void removePlayer(ServerPlayer player) {
        Integer removed = this.pending.remove(player.getUUID());
        if (removed != null) {
            this.pendingTotal -= removed;
        }
    }

    public synchronized void stopAll() {
        this.pending.clear();
        this.pendingTotal = 0;
    }

    synchronized boolean admit(UUID player) {
        int current = this.pending.getOrDefault(player, 0);
        if (current >= MAX_PENDING_PER_PLAYER || this.pendingTotal >= MAX_PENDING_TOTAL) {
            return false;
        }
        this.pending.put(player, current + 1);
        this.pendingTotal++;
        return true;
    }

    synchronized void release(UUID player) {
        Integer current = this.pending.get(player);
        if (current == null) {
            return;
        }
        if (current <= 1) {
            this.pending.remove(player);
        } else {
            this.pending.put(player, current - 1);
        }
        this.pendingTotal--;
    }

    private void send(MinecraftServer server, ServerPlayer player, int transportId, InspectionResult result) {
        try {
            this.encoder.execute(() -> {
                List<ForwardedCompanionPayload> payloads;
                try {
                    payloads = new ForwardedInspectionResult(transportId, InspectionCodec.encode(result).json())
                            .toPayloads();
                } catch (RuntimeException exception) {
                    TotalDebug.LOGGER.error("Unable to encode inspection {}", transportId, exception);
                    payloads = small(transportId, InspectionResult.Status.FAILED,
                            "Unable to encode the inspection; see the server log.");
                }
                deliver(server, player, payloads);
            });
        } catch (RejectedExecutionException overloaded) {
            deliver(server, player, small(transportId, InspectionResult.Status.BUSY,
                    "The server's inspection encoder is busy. Try again shortly."));
        }
    }

    private static List<ForwardedCompanionPayload> small(int transportId, InspectionResult.Status status,
                                                         String message) {
        return new ForwardedInspectionResult(transportId,
                InspectionCodec.encode(InspectionResult.of(status, message)).json()).toPayloads();
    }

    private static void deliver(MinecraftServer server, ServerPlayer player, List<ForwardedCompanionPayload> payloads) {
        server.execute(() -> {
            if (server.getPlayerList().getPlayer(player.getUUID()) != player
                    || !player.connection.hasChannel(ForwardedCompanionPayload.TYPE)) {
                return;
            }
            for (ForwardedCompanionPayload payload : payloads) {
                player.connection.send(payload);
            }
        });
    }
}
