package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedInspectionResult;
import com.github.minecraft_ta.totaldebug.network.ForwardedTransfer;
import com.github.minecraft_ta.totaldebug.network.InspectServerPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Routes Companion inspection requests to the logical server, or builds a labeled client copy when the server does
 * not offer inspection or refuses it. All state is touched on the client thread.
 */
public final class ClientInspectionService {
    static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(20);

    /** Sends requests to the logical server over NeoForge networking. */
    public interface ServerTransport {
        boolean available();

        void send(InspectServerPayload payload);
    }

    /** Builds a client copy of an inspection from the client's own world. */
    public interface LocalInspector {
        InspectionResult inspect(SubjectRef subject, boolean includeRaw);
    }

    /** Delivers an encoded result to Companion. */
    public interface ResultSink {
        void send(int requestId, String json);
    }

    private record Pending(int requestId, SubjectRef subject, boolean includeRaw, long deadline) {
    }

    private final ServerTransport transport;
    private final LocalInspector local;
    private final ResultSink sink;
    private final Executor clientThread;
    private final LongSupplier clock;
    private final Map<Integer, Pending> pending = new HashMap<>();
    private final ForwardedTransfer.Assembler assembler = ForwardedInspectionResult.assembler();
    private long nextTransportId = 1;

    public ClientInspectionService(ServerTransport transport, LocalInspector local, ResultSink sink,
                                   Executor clientThread, LongSupplier clock) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.local = Objects.requireNonNull(local, "local");
        this.sink = Objects.requireNonNull(sink, "sink");
        this.clientThread = Objects.requireNonNull(clientThread, "clientThread");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Called on the Companion transport thread. */
    public void handleRequest(InspectRequestMessage message) {
        int requestId = message.requestId();
        int flags = message.flags();
        SubjectRef subject;
        try {
            subject = message.subject();
        } catch (IllegalArgumentException exception) {
            reply(requestId, InspectionResult.of(InspectionResult.Status.FAILED,
                    "Invalid subject: " + exception.getMessage()));
            return;
        }
        this.clientThread.execute(() -> start(requestId, subject, flags));
    }

    private void start(int requestId, SubjectRef subject, int flags) {
        boolean includeRaw = (flags & InspectRequestMessage.INCLUDE_RAW) != 0;
        if ((flags & InspectRequestMessage.CLIENT_ONLY) != 0) {
            replyLocal(requestId, subject, includeRaw, "Showing the client's copy as requested.");
            return;
        }
        if (!this.transport.available()) {
            replyLocal(requestId, subject, includeRaw,
                    "This server does not offer TotalDebug inspection. Showing the client's copy.");
            return;
        }
        if (this.nextTransportId > Integer.MAX_VALUE) {
            reply(requestId, InspectionResult.of(InspectionResult.Status.FAILED,
                    "Inspection id space exhausted; restart Minecraft."));
            return;
        }
        // Transport ids are never reused during this client's lifetime, so a late answer cannot match a new request.
        int transportId = (int) this.nextTransportId++;
        this.pending.put(transportId, new Pending(requestId, subject, includeRaw, this.clock.getAsLong() + TIMEOUT_NANOS));
        try {
            this.transport.send(new InspectServerPayload(transportId, subject.format(), includeRaw
                    ? InspectRequestMessage.INCLUDE_RAW
                    : 0));
        } catch (RuntimeException exception) {
            this.pending.remove(transportId);
            reply(requestId, InspectionResult.of(InspectionResult.Status.FAILED,
                    "Unable to send the inspection request: " + exception.getMessage()));
        }
    }

    /** Called on the client thread for payloads routed to {@link ForwardedInspectionResult#MESSAGE_ID}. */
    public void handleForwardedPayload(ForwardedCompanionPayload payload) {
        ForwardedTransfer.Chunk chunk;
        try {
            chunk = ForwardedInspectionResult.decodeChunk(payload);
        } catch (IllegalArgumentException exception) {
            TotalDebug.LOGGER.warn("Discarding an invalid forwarded inspection chunk", exception);
            return;
        }
        if (!this.pending.containsKey(chunk.correlation())) {
            TotalDebug.LOGGER.debug("Discarding an inspection chunk for inactive request {}", chunk.correlation());
            return;
        }
        String json;
        try {
            var completed = this.assembler.accept(chunk);
            if (completed.isEmpty()) {
                return;
            }
            json = ForwardedInspectionResult.fromTransfer(completed.orElseThrow()).json();
        } catch (IllegalArgumentException exception) {
            TotalDebug.LOGGER.warn("Discarding an invalid forwarded inspection", exception);
            Pending failed = this.pending.remove(chunk.correlation());
            reply(failed.requestId(), InspectionResult.of(InspectionResult.Status.FAILED,
                    "The server sent an invalid inspection."));
            return;
        }
        Pending request = this.pending.remove(chunk.correlation());
        InspectionResult result;
        try {
            result = InspectionCodec.decode(json);
        } catch (JsonParseException exception) {
            TotalDebug.LOGGER.warn("Discarding an invalid inspection from the server", exception);
            reply(request.requestId(), InspectionResult.of(InspectionResult.Status.FAILED,
                    "The server sent an invalid inspection."));
            return;
        }
        if (result.status() == InspectionResult.Status.DENIED) {
            replyLocal(request.requestId(), request.subject(), request.includeRaw(),
                    result.message() + " Showing the client's copy.");
            return;
        }
        this.sink.send(request.requestId(), json);
    }

    /** Fails requests the server has not answered in time. Called every client tick. */
    public void expire() {
        long now = this.clock.getAsLong();
        List<Map.Entry<Integer, Pending>> expired = new ArrayList<>();
        for (Map.Entry<Integer, Pending> entry : this.pending.entrySet()) {
            if (now - entry.getValue().deadline() > 0) {
                expired.add(entry);
            }
        }
        for (Map.Entry<Integer, Pending> entry : expired) {
            this.pending.remove(entry.getKey());
            reply(entry.getValue().requestId(), InspectionResult.of(InspectionResult.Status.FAILED,
                    "The server did not answer within " + TimeUnit.NANOSECONDS.toSeconds(TIMEOUT_NANOS) + " seconds."));
        }
    }

    /** Fails every pending request when the client leaves the server. */
    public void onServerDisconnect() {
        this.assembler.clear();
        List<Pending> abandoned = new ArrayList<>(this.pending.values());
        this.pending.clear();
        for (Pending request : abandoned) {
            reply(request.requestId(), InspectionResult.of(InspectionResult.Status.UNAVAILABLE,
                    "Disconnected from the game server."));
        }
    }

    /** Forgets pending requests when the Companion session ends; there is no one left to answer. */
    public void close() {
        this.assembler.clear();
        this.pending.clear();
    }

    int pendingCount() {
        return this.pending.size();
    }

    private void replyLocal(int requestId, SubjectRef subject, boolean includeRaw, String notice) {
        InspectionResult result = this.local.inspect(subject, includeRaw);
        if (result.status() == InspectionResult.Status.OK) {
            Inspection inspection = result.inspection().withNotice(Notice.warning(notice));
            result = InspectionResult.ok(inspection);
        }
        reply(requestId, result);
    }

    private void reply(int requestId, InspectionResult result) {
        String json;
        try {
            json = InspectionCodec.encode(result).json();
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.error("Unable to encode inspection {}", requestId, exception);
            json = InspectionCodec.encode(InspectionResult.of(InspectionResult.Status.FAILED,
                    "Unable to encode the inspection; see the game log.")).json();
        }
        this.sink.send(requestId, json);
    }
}
