package com.github.minecraft_ta.totaldebug.client.behavior;

import com.github.minecraft_ta.totaldebug.network.DebugBehaviorRequestPayload;
import com.github.minecraft_ta.totaldebug.network.ForwardedDebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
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
                () -> "Join a world", chunk -> fail("No request should be sent"), inventory -> true);
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        assertEquals(new DebugBehaviorResult(request.requestId(), false, "Join a world", "", null), results.getFirst());
    }

    @Test void forwardsOneCorrelatedResponseAndDropsStaleResponses() {
        var results = new ArrayList<DebugBehaviorResult>();
        var sent = new ArrayList<DebugBehaviorRequestPayload>();
        var service = new ClientDebugBehaviorService(results::add, Runnable::run, () -> "", sent::add, inventory -> true);
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        assertEquals(1, sent.size());
        var result = new DebugBehaviorResult(request.requestId(), true, "Ready", "runtime", UUID.randomUUID());
        service.handleForwardedPayload(ForwardedDebugBehaviorResult.encode(result));
        service.handleForwardedPayload(ForwardedDebugBehaviorResult.encode(result));
        assertEquals(java.util.List.of(result), results);
    }

    @Test void disconnectFailsPendingRequestsAndDiscardsQueuedRequestsFromOldSession() {
        var results = new ArrayList<DebugBehaviorResult>();
        var tasks = new ArrayList<Runnable>();
        var sent = new ArrayList<DebugBehaviorRequestPayload>();
        var service = new ClientDebugBehaviorService(results::add, tasks::add, () -> "", sent::add, inventory -> true);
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
                new DebugBehaviorResult(request.requestId(), true, "Stale", "runtime", UUID.randomUUID())));
        assertEquals(1, results.size());
    }

    @Test void disconnectReportsRequestsStillWaitingForTheGameThread() {
        var results = new ArrayList<DebugBehaviorResult>();
        var tasks = new ArrayList<Runnable>();
        var service = new ClientDebugBehaviorService(results::add, tasks::add, () -> "",
                chunk -> fail("A disconnected request must not be sent"), inventory -> true);
        var request = request();
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        service.onServerDisconnect();
        tasks.removeFirst().run();
        assertEquals(request.requestId(), results.getFirst().requestId());
        assertFalse(results.getFirst().success());
    }

    @Test void inventoryChangeBeforeGameThreadDispatchRejectsCompiledApply() {
        var results = new ArrayList<DebugBehaviorResult>();
        var tasks = new ArrayList<Runnable>();
        var inventory = new java.util.concurrent.atomic.AtomicReference<>("compiled-inventory");
        var service = new ClientDebugBehaviorService(results::add, tasks::add, () -> "",
                chunk -> fail("Stale compiled classes must not reach the server"), id -> id.equals(inventory.get()));
        UUID id = UUID.randomUUID();
        var definition = new DebugBehaviorDefinition(id, "Behavior", DebugBehaviorDefinition.Kind.ITEM,
                "class Behavior {}", "Behavior", "compiled-bundle", "server-runtime");
        var request = new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.APPLY,
                id, definition, UUID.randomUUID(), "compiled-inventory");
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        inventory.set("replacement-inventory");
        tasks.removeFirst().run();
        assertEquals(request.requestId(), results.getFirst().requestId());
        assertFalse(results.getFirst().success());
        assertTrue(results.getFirst().message().contains("runtime inventory is stale"));
    }

    @Test void lostMutationAcknowledgementReportsUnknownOutcome() {
        var results = new ArrayList<DebugBehaviorResult>();
        var service = new ClientDebugBehaviorService(results::add, Runnable::run, () -> "", chunk -> { }, inventory -> true);
        var request = new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.BIND_HELD,
                UUID.randomUUID(), null, UUID.randomUUID(), null);
        service.handleRequest(new DebugBehaviorRequestMessage(request));
        service.onServerDisconnect();
        assertTrue(results.getFirst().message().contains("Bind outcome is unknown"));
    }

    private static DebugBehaviorRequest request() {
        return new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.PREPARE, null, null, null, null);
    }
}
