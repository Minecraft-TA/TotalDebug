package com.github.minecraft_ta.totalDebugCompanion.inspection;

import static org.junit.jupiter.api.Assertions.*;

import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totalDebugCompanion.session.CompanionProfile;
import com.github.minecraft_ta.totalDebugCompanion.storage.InstanceState;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

class WorldInspectionServiceTest {
    @TempDir Path directory;
    private final List<ProjectScope> scopes = new ArrayList<>();

    private ProjectScope scope(String name) {
        var scope =
                new ProjectScope(
                        new Object(),
                        new CompanionProfile(name, directory.resolve(name), directory),
                        InstanceState.inMemory());
        scopes.add(scope);
        return scope;
    }

    @AfterEach
    void cleanup() throws Exception {
        for (var scope : scopes) {
            scope.retire();
            scope.close();
        }
    }

    private BlockTarget target() {
        return new BlockTarget(
                UUID.randomUUID().toString(),
                "minecraft:overworld",
                1,
                64,
                2,
                BlockTarget.Face.NORTH);
    }

    @Test
    void servesWithoutRuntimeIndexAndCorrelatesOnlyItsOwnResponse() throws Exception {
        {
            var scope = scope("one");
            var sent = new ArrayList<InspectionRequest>();
            try (var service =
                    new WorldInspectionService(
                            () -> scope,
                            request -> {
                                sent.add(request);
                                return true;
                            })) {
                var future = service.request(target());
                assertNull(scope.runtime());
                service.received(
                        InspectionResult.failed(UUID.randomUUID().toString(), "unrelated"));
                assertFalse(future.isDone());
                service.received(InspectionResult.failed(sent.getFirst().id(), "Unavailable"));
                assertEquals("Unavailable", future.join().error());
            }
        }
    }

    @Test
    void lateReplyCannotCrossAProjectSwitch() throws Exception {
        {
            var first = scope("one");
            var second = scope("two");
            var current = new AtomicReference<>(first);
            var sent = new ArrayList<InspectionRequest>();
            try (var service =
                    new WorldInspectionService(
                            current::get,
                            request -> {
                                sent.add(request);
                                return true;
                            })) {
                var future = service.request(target());
                current.set(second);
                service.received(InspectionResult.failed(sent.getFirst().id(), "old reply"));
                assertTrue(future.isCompletedExceptionally());
            }
        }
    }

    @Test
    void disconnectAndCancellationReleaseRequestCapacity() throws Exception {
        var scope = scope("one");
        try (var service = new WorldInspectionService(() -> scope, request -> true)) {
            var first = service.request(target());
            var second = service.request(target());
            service.request(target());
            service.request(target());
            assertTrue(service.request(target()).isCompletedExceptionally());
            first.cancel(false);
            assertFalse(service.request(target()).isDone());
            service.disconnected();
            assertTrue(second.isCompletedExceptionally());
            assertFalse(service.request(target()).isDone());
            service.close();
            assertTrue(service.request(target()).isCompletedExceptionally());
        }
    }

    @Test
    void disconnectedTransportFailsImmediately() throws Exception {
        var scope = scope("one");
        try (var service = new WorldInspectionService(() -> scope, request -> false)) {
            assertTrue(service.request(target()).isCompletedExceptionally());
        }
    }
}
