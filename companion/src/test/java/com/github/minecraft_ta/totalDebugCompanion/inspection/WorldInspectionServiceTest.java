package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totalDebugCompanion.session.CompanionProfile;
import com.github.minecraft_ta.totalDebugCompanion.storage.InstanceState;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectionResultMessage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldInspectionServiceTest {
    private final ProjectScope project = new ProjectScope(new Object(),
            new CompanionProfile("test", Path.of("data"), Path.of("game")), InstanceState.inMemory());
    private final FakeTransport transport = new FakeTransport();
    private boolean connected = true;

    @AfterEach
    void closeProject() throws Exception {
        this.project.retire();
        this.project.close();
    }

    @Test
    void correlatesResultsByRequestId() throws Exception {
        WorldInspectionService service = service();

        CompletableFuture<InspectionResult> first = service.request(InspectionFixtures.FURNACE, 0);
        CompletableFuture<InspectionResult> second = service.request(InspectionFixtures.HOPPER,
                InspectRequestMessage.INCLUDE_RAW);
        this.transport.deliver(new InspectionResultMessage(this.transport.sent.get(1).requestId(),
                InspectionResult.ok(InspectionFixtures.hopperBlocked(10, 0))));
        this.transport.deliver(new InspectionResultMessage(this.transport.sent.get(0).requestId(),
                InspectionResult.ok(InspectionFixtures.furnaceBlocked())));

        assertEquals(InspectionFixtures.FURNACE, first.get(5, TimeUnit.SECONDS).inspection().subject());
        assertEquals(InspectionFixtures.HOPPER, second.get(5, TimeUnit.SECONDS).inspection().subject());
        assertTrue(this.transport.sent.get(1).hasFlag(InspectRequestMessage.INCLUDE_RAW));
        assertEquals(0, service.pendingCount());
    }

    @Test
    void failsFastWhenMinecraftIsNotConnected() {
        this.connected = false;

        CompletableFuture<InspectionResult> result = service().request(InspectionFixtures.FURNACE, 0);

        assertEquals("Minecraft is not connected", failure(result).getMessage());
        assertTrue(this.transport.sent.isEmpty());
    }

    @Test
    void failsWhenTheMessageCannotBeQueued() {
        this.transport.accept = false;
        WorldInspectionService service = service();

        CompletableFuture<InspectionResult> result = service.request(InspectionFixtures.FURNACE, 0);

        assertInstanceOf(IllegalStateException.class, failure(result));
        assertEquals(0, service.pendingCount());
    }

    @Test
    void disconnectingFailsPendingRequestsAndLateResultsAreIgnored() {
        WorldInspectionService service = service();
        CompletableFuture<InspectionResult> result = service.request(InspectionFixtures.FURNACE, 0);

        service.runtimeDisconnected();
        this.transport.deliver(new InspectionResultMessage(this.transport.sent.getFirst().requestId(),
                InspectionResult.ok(InspectionFixtures.furnaceBlocked())));

        assertEquals("Minecraft disconnected before the inspection finished", failure(result).getMessage());
        assertEquals(0, service.pendingCount());
    }

    @Test
    void anInvalidDocumentFailsOnlyItsRequest() {
        WorldInspectionService service = service();
        CompletableFuture<InspectionResult> result = service.request(InspectionFixtures.FURNACE, 0);

        this.transport.deliver(new InspectionResultMessage(this.transport.sent.getFirst().requestId(), "{\"status\":\"OK\"}"));

        assertEquals("Minecraft sent an invalid inspection", failure(result).getMessage());
    }

    @Test
    void closingRemovesTheListenerAndRejectsNewRequests() {
        WorldInspectionService service = service();
        CompletableFuture<InspectionResult> pending = service.request(InspectionFixtures.FURNACE, 0);

        service.close();

        assertNull(this.transport.listener);
        assertEquals("The project was closed", failure(pending).getMessage());
        assertEquals("The project was closed", failure(service.request(InspectionFixtures.FURNACE, 0)).getMessage());
    }

    @Test
    void aRetiredProjectAdmitsNoRequests() {
        WorldInspectionService service = service();
        this.project.retire();

        assertInstanceOf(IllegalStateException.class, failure(service.request(InspectionFixtures.FURNACE, 0)));
        assertTrue(this.transport.sent.isEmpty());
    }

    @Test
    void baselinesAreKeptPerSubject() {
        InspectionSnapshots snapshots = service().snapshots();
        snapshots.capture(InspectionFixtures.hopperBlocked(10, 0));
        snapshots.capture(InspectionFixtures.furnaceBlocked());

        assertEquals(InspectionFixtures.FURNACE, snapshots.baselines().getFirst().subject());
        assertEquals(10, snapshots.baseline(InspectionFixtures.HOPPER).capture().gameTime());
        snapshots.clear(InspectionFixtures.furnaceBlocked());
        assertNull(snapshots.baseline(InspectionFixtures.FURNACE));
    }

    private WorldInspectionService service() {
        return new WorldInspectionService(this.transport, this.project, () -> this.connected);
    }

    private static Throwable failure(CompletableFuture<?> future) {
        ExecutionException failure = assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS));
        return failure.getCause();
    }

    private static final class FakeTransport implements WorldInspectionService.Transport {
        private final List<InspectRequestMessage> sent = new ArrayList<>();
        private Consumer<InspectionResultMessage> listener;
        private boolean accept = true;

        @Override
        public boolean send(InspectRequestMessage message) {
            if (this.accept) this.sent.add(message);
            return this.accept;
        }

        @Override
        public void addResultListener(Consumer<InspectionResultMessage> listener) {
            this.listener = listener;
        }

        @Override
        public void removeResultListener(Consumer<InspectionResultMessage> listener) {
            if (this.listener == listener) this.listener = null;
        }

        void deliver(InspectionResultMessage message) {
            if (this.listener != null) this.listener.accept(message);
        }
    }
}
