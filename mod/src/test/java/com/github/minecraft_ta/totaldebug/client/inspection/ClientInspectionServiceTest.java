package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.network.ForwardedInspectionResult;
import com.github.minecraft_ta.totaldebug.network.InspectServerPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Identity;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.message.InspectRequestPayload;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientInspectionServiceTest {
    private static final SubjectRef FURNACE = new SubjectRef.Block(
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 64, 0));

    private final List<InspectServerPayload> sent = new ArrayList<>();
    private final List<Reply> replies = new ArrayList<>();
    private final AtomicLong clock = new AtomicLong();
    private boolean serverAvailable = true;

    @Test
    void buildsALabeledClientCopyWhenTheServerHasNoInspection() {
        this.serverAvailable = false;
        ClientInspectionService service = service();

        service.handleRequest(new InspectRequestMessage(3, FURNACE, 0));

        assertTrue(this.sent.isEmpty());
        Inspection inspection = onlyReply(3).inspection();
        assertEquals(Capture.Authority.CLIENT_COPY, inspection.capture().authority());
        assertEquals(Notice.Severity.WARNING, inspection.notices().getLast().severity());
        assertTrue(inspection.notices().getLast().text().contains("does not offer TotalDebug inspection"));
    }

    @Test
    void clientOnlyRequestsNeverReachTheServer() {
        service().handleRequest(new InspectRequestMessage(4, FURNACE, InspectRequestMessage.CLIENT_ONLY));

        assertTrue(this.sent.isEmpty());
        assertEquals(InspectionResult.Status.OK, onlyReply(4).status());
    }

    @Test
    void forwardsTheServerAnswerUnchanged() {
        ClientInspectionService service = service();
        service.handleRequest(new InspectRequestMessage(5, FURNACE, InspectRequestMessage.INCLUDE_RAW));
        InspectServerPayload request = this.sent.getFirst();
        String serverJson = InspectionCodec.encode(InspectionResult.ok(inspection(Capture.Side.SERVER,
                Capture.Authority.AUTHORITATIVE))).json();

        new ForwardedInspectionResult(request.transportId(), serverJson).toPayloads()
                .forEach(service::handleForwardedPayload);

        assertEquals(FURNACE.format(), request.subject());
        assertEquals(InspectRequestMessage.INCLUDE_RAW, request.flags());
        assertEquals(List.of(new Reply(5, serverJson)), this.replies);
        assertEquals(0, service.pendingCount());
    }

    @Test
    void aDenialFallsBackToALabeledClientCopy() {
        ClientInspectionService service = service();
        service.handleRequest(new InspectRequestMessage(6, FURNACE, 0));
        String denied = InspectionCodec.encode(InspectionResult.of(InspectionResult.Status.DENIED,
                "Inspection requires operator permission on this server.")).json();

        new ForwardedInspectionResult(this.sent.getFirst().transportId(), denied).toPayloads()
                .forEach(service::handleForwardedPayload);

        Inspection inspection = onlyReply(6).inspection();
        assertEquals(Capture.Authority.CLIENT_COPY, inspection.capture().authority());
        assertEquals("Inspection requires operator permission on this server. Showing the client's copy.",
                inspection.notices().getLast().text());
    }

    @Test
    void unansweredRequestsExpireAndLateAnswersAreIgnored() {
        ClientInspectionService service = service();
        service.handleRequest(new InspectRequestMessage(7, FURNACE, 0));
        int transportId = this.sent.getFirst().transportId();

        service.expire();
        assertTrue(this.replies.isEmpty());
        this.clock.addAndGet(ClientInspectionService.TIMEOUT_NANOS + 1);
        service.expire();

        assertEquals(InspectionResult.Status.FAILED, onlyReply(7).status());
        new ForwardedInspectionResult(transportId, InspectionCodec.encode(InspectionResult.ok(
                inspection(Capture.Side.SERVER, Capture.Authority.AUTHORITATIVE))).json()).toPayloads()
                .forEach(service::handleForwardedPayload);
        assertEquals(1, this.replies.size());
    }

    @Test
    void disconnectingFailsPendingRequests() {
        ClientInspectionService service = service();
        service.handleRequest(new InspectRequestMessage(8, FURNACE, 0));
        service.handleRequest(new InspectRequestMessage(9, FURNACE, 0));

        service.onServerDisconnect();

        assertEquals(2, this.replies.size());
        assertEquals(InspectionResult.Status.UNAVAILABLE, InspectionCodec.decode(this.replies.getFirst().json()).status());
        assertEquals(0, service.pendingCount());
    }

    @Test
    void transportIdsAreNeverReused() {
        ClientInspectionService service = service();

        service.handleRequest(new InspectRequestMessage(1, FURNACE, 0));
        service.onServerDisconnect();
        service.handleRequest(new InspectRequestMessage(1, FURNACE, 0));

        assertEquals(2, this.sent.size());
        assertTrue(this.sent.get(0).transportId() != this.sent.get(1).transportId());
    }

    @Test
    void anInvalidSubjectFailsWithoutAnyWork() {
        ByteBufferOutputStream output = new ByteBufferOutputStream();
        new InspectRequestPayload(10, "block nowhere", 0).write(output);
        ByteBuffer buffer = output.getBuffer().duplicate();
        buffer.flip();
        InspectRequestMessage message = new InspectRequestMessage();
        message.read(new ByteBufferInputStream(buffer));

        service().handleRequest(message);

        assertTrue(this.sent.isEmpty());
        assertEquals(InspectionResult.Status.FAILED, onlyReply(10).status());
    }

    private ClientInspectionService service() {
        return new ClientInspectionService(
                new ClientInspectionService.ServerTransport() {
                    @Override
                    public boolean available() {
                        return ClientInspectionServiceTest.this.serverAvailable;
                    }

                    @Override
                    public void send(InspectServerPayload payload) {
                        ClientInspectionServiceTest.this.sent.add(payload);
                    }
                },
                (subject, includeRaw) -> InspectionResult.ok(inspection(Capture.Side.CLIENT,
                        Capture.Authority.CLIENT_COPY)),
                (requestId, json) -> this.replies.add(new Reply(requestId, json)),
                Runnable::run,
                this.clock::get
        );
    }

    private InspectionResult onlyReply(int requestId) {
        assertEquals(1, this.replies.size());
        assertEquals(requestId, this.replies.getFirst().requestId());
        return InspectionCodec.decode(this.replies.getFirst().json());
    }

    private static Inspection inspection(Capture.Side side, Capture.Authority authority) {
        return new Inspection(FURNACE, new Identity("Furnace", "minecraft:furnace", "overworld 0 64 0", List.of()),
                new Capture(side, authority, "minecraft:overworld", 10L, 20L, 5), null, List.of(), List.of(), null);
    }

    private record Reply(int requestId, String json) {
    }
}
