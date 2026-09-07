package com.github.minecraft_ta.totaldebug.client.behavior;

import com.github.minecraft_ta.totaldebug.network.DebugBehaviorRequestPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedDebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.scnet.DebugBehaviorRequestMessage;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ClientDebugBehaviorServiceTest {
    @Test void missingServerReportsFailureWithoutSending() {
        var results = new ArrayList<DebugBehaviorResult>();
        var service = new ClientDebugBehaviorService(results::add, Runnable::run,
                () -> "Join a world", chunk -> fail("No request should be sent"));
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        assertEquals(new DebugBehaviorResult(request.requestId(), false, "Join a world", ""), results.getFirst());
    }

    @Test void forwardsOneCorrelatedResponseAndDropsStaleResponses() {
        var results = new ArrayList<DebugBehaviorResult>();
        var sent = new ArrayList<DebugBehaviorRequestPayload>();
        var service = new ClientDebugBehaviorService(results::add, Runnable::run, () -> "", sent::add);
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        assertEquals(1, sent.size());
        var result = new DebugBehaviorResult(request.requestId(), true, "Ready", "runtime");
        service.handleForwardedPayload(ForwardedDebugBehaviorResult.encode(result));
        service.handleForwardedPayload(ForwardedDebugBehaviorResult.encode(result));
        assertEquals(java.util.List.of(result), results);
    }

    @Test void disconnectFailsPendingRequestsAndDiscardsQueuedRequestsFromOldSession() {
        var results = new ArrayList<DebugBehaviorResult>();
        var tasks = new ArrayList<Runnable>();
        var sent = new ArrayList<DebugBehaviorRequestPayload>();
        var service = new ClientDebugBehaviorService(results::add, tasks::add, () -> "", sent::add);
        service.handleRequest(new DebugBehaviorRequestMessage(request()));
        service.close();
        tasks.removeFirst().run();
        assertTrue(sent.isEmpty());
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        tasks.removeFirst().run();
        service.onServerDisconnect();
        assertEquals(request.requestId(), results.getFirst().requestId());
        assertFalse(results.getFirst().success());
        service.handleForwardedPayload(ForwardedDebugBehaviorResult.encode(
                new DebugBehaviorResult(request.requestId(), true, "Stale", "runtime")));
        assertEquals(1, results.size());
    }

    @Test void disconnectReportsRequestsStillWaitingForTheGameThread() {
        var results = new ArrayList<DebugBehaviorResult>();
        var tasks = new ArrayList<Runnable>();
        var service = new ClientDebugBehaviorService(results::add, tasks::add, () -> "",
                chunk -> fail("A disconnected request must not be sent"));
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        service.onServerDisconnect();
        tasks.removeFirst().run();
        assertEquals(request.requestId(), results.getFirst().requestId());
        assertFalse(results.getFirst().success());
    }

    private static DebugBehaviorRequest request() {
        return new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.PREPARE, null, null);
    }
}
