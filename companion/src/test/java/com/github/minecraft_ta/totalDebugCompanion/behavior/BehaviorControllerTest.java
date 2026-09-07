package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class BehaviorControllerTest {
    @TempDir Path directory;

    @Test void autosaveWritesOnlySourceWithoutCompilingOrInstalling() throws Exception {
        var fixture = new Fixture();
        var changed = fixture.document.withSource("new source");
        fixture.controller.save(changed);
        assertFalse(fixture.controller.isSaved(changed));
        fixture.worker.drain();
        assertEquals(changed, BehaviorDocument.read(fixture.path));
        assertTrue(fixture.controller.isSaved(changed));
        assertEquals(0, fixture.compiles.get());
        assertTrue(fixture.requests.isEmpty());
    }

    @Test void applyCapturesSourceAndWaitsForCompilationBeforeInstall() throws Exception {
        var fixture = new Fixture();
        var applied = fixture.document.withSource("applied version");
        fixture.controller.apply(applied);
        fixture.worker.drain();
        assertEquals(List.of(PREPARE), fixture.actions());
        assertEquals(1, fixture.compiles.get());
        fixture.controller.save(applied.withSource("later autosaved draft"));
        fixture.worker.drain();
        fixture.compilation.complete(new BehaviorController.Compiled("compiled bundle", "client-index"));
        assertEquals(List.of(PREPARE, APPLY), fixture.actions());
        var install = fixture.requests.getLast().definition();
        assertEquals(applied.id(), install.id());
        assertEquals("applied version", install.source());
        assertEquals("compiled bundle", install.classBundle());
        assertEquals("server-runtime", install.runtimeIdentity());
        assertEquals(fixture.worldSessionId, fixture.requests.getLast().worldSessionId());
        assertEquals("client-index", fixture.requests.getLast().compilationInventoryId());
        assertEquals("later autosaved draft", BehaviorDocument.read(fixture.path).source());
        assertFalse(fixture.statuses.getLast().failure());
        assertFalse(fixture.statuses.getLast().busy());
    }

    @Test void compileFailureNeverInstallsAndAllowsRetry() throws Exception {
        var fixture = new Fixture();
        fixture.controller.apply(fixture.document);
        fixture.worker.drain();
        fixture.compilation.completeExceptionally(new IllegalArgumentException("line 7: type mismatch"));
        assertEquals(List.of(PREPARE), fixture.actions());
        assertEquals("line 7: type mismatch", fixture.statuses.getLast().message());
        assertTrue(fixture.statuses.getLast().failure());
        fixture.compilation = new CompletableFuture<>();
        fixture.controller.apply(fixture.document);
        fixture.worker.drain();
        assertEquals(2, fixture.compiles.get());
    }

    @Test void sourceSaveFailurePreventsApplyAndReportsTheFailure() throws Exception {
        var fixture = new Fixture();
        java.nio.file.Files.delete(fixture.path);
        java.nio.file.Files.createDirectory(fixture.path);
        fixture.controller.apply(fixture.document);
        fixture.worker.drain();
        assertEquals(List.of(PREPARE), fixture.actions());
        assertEquals(0, fixture.compiles.get());
        assertTrue(fixture.statuses.getLast().failure());
        assertFalse(fixture.statuses.getLast().busy());
        assertFalse(fixture.controller.isSaved(fixture.document));
    }

    @Test void prepareFailurePreventsCompilation() throws Exception {
        var fixture = new Fixture();
        var statuses = new ArrayList<BehaviorController.Status>();
        var controller = new BehaviorController(fixture.path, fixture.document, document -> {
            fail("Prepare failed, so compilation must not start");
            return CompletableFuture.completedFuture(new BehaviorController.Compiled("bundle", "client-index"));
        }, request -> CompletableFuture.failedFuture(new IllegalStateException("Minecraft is disconnected")),
                fixture.worker, Runnable::run, statuses::add);
        controller.apply(fixture.document);
        fixture.worker.drain();
        assertTrue(statuses.getLast().failure());
        assertEquals("Minecraft is disconnected", statuses.getLast().message());
    }

    @Test void rejectedInstallIsAnErrorAndDoesNotBind() throws Exception {
        var fixture = new Fixture();
        fixture.rejectApply = true;
        fixture.controller.apply(fixture.document);
        fixture.worker.drain();
        fixture.compilation.complete(new BehaviorController.Compiled("bundle", "client-index"));
        assertEquals(List.of(PREPARE, APPLY), fixture.actions());
        assertTrue(fixture.statuses.getLast().failure());
        assertEquals("Previous behavior retained", fixture.statuses.getLast().message());
    }

    @Test void worldSwitchDuringCompilationUsesOriginalTokenAndDoesNotRetry() throws Exception {
        var fixture = new Fixture();
        var originalWorld = java.util.UUID.randomUUID();
        var currentWorld = new java.util.concurrent.atomic.AtomicReference<>(originalWorld);
        var requests = new ArrayList<DebugBehaviorRequest>();
        var statuses = new ArrayList<BehaviorController.Status>();
        var controller = new BehaviorController(fixture.path, fixture.document, document -> fixture.compilation,
                request -> {
                    requests.add(request);
                    boolean current = request.action() == PREPARE || currentWorld.get().equals(request.worldSessionId());
                    return CompletableFuture.completedFuture(new DebugBehaviorResult(request.requestId(), current,
                            current ? "Prepared" : "The world changed; apply again in the intended world",
                            "same-runtime", currentWorld.get()));
                }, fixture.worker, Runnable::run, statuses::add);
        controller.apply(fixture.document);
        assertEquals(PREPARE, requests.getFirst().action());
        fixture.worker.drain();
        currentWorld.set(java.util.UUID.randomUUID());
        fixture.compilation.complete(new BehaviorController.Compiled("bundle", "client-index"));
        assertEquals(2, requests.size());
        assertEquals(originalWorld, requests.getLast().worldSessionId());
        assertTrue(statuses.getLast().failure());
        assertEquals("The world changed; apply again in the intended world", statuses.getLast().message());
    }

    @Test void bindUsesOnlySavedIdentityAndDoesNotCompileAnEditedDraft() throws Exception {
        var fixture = new Fixture();
        fixture.controller.bind(fixture.document.withSource("invalid draft"), false);
        fixture.controller.bind(fixture.document, true);
        assertEquals(List.of(PREPARE, BIND_HELD, PREPARE, BIND_TARGETED_BLOCK), fixture.actions());
        for (var request : fixture.requests) {
            assertEquals(fixture.document.id(), request.definitionId());
            assertNull(request.definition());
            assertNull(request.compilationInventoryId());
            assertEquals(request.action() == PREPARE ? null : fixture.worldSessionId, request.worldSessionId());
        }
        assertEquals(0, fixture.compiles.get());
    }

    @Test void completionFromWorkerPublishesOnTheEdt() throws Exception {
        Path path = directory.resolve("Threaded.tdbehavior");
        var document = BehaviorDocument.create(path, "Threaded", Kind.ITEM);
        var result = new CompletableFuture<DebugBehaviorResult>();
        var finished = new CompletableFuture<Boolean>();
        var controller = new BehaviorController(path, document,
                source -> CompletableFuture.failedFuture(new AssertionError("Binding must not compile")),
                request -> request.action() == PREPARE
                        ? CompletableFuture.completedFuture(new DebugBehaviorResult(request.requestId(), true, "Ready", "runtime", java.util.UUID.randomUUID()))
                        : result,
                Runnable::run, SwingUtilities::invokeLater, status -> {
                    if (!status.busy()) finished.complete(SwingUtilities.isEventDispatchThread());
                });
        SwingUtilities.invokeAndWait(() -> controller.bind(document, false));
        result.complete(new DebugBehaviorResult(java.util.UUID.randomUUID(), true, "Bound", "runtime", java.util.UUID.randomUUID()));
        assertTrue(finished.get(5, java.util.concurrent.TimeUnit.SECONDS));
    }

    private final class Fixture {
        final Path path = directory.resolve("Counter.tdbehavior");
        final BehaviorDocument document = BehaviorDocument.create(path, "Counter", Kind.ITEM);
        final QueuedExecutor worker = new QueuedExecutor();
        final List<DebugBehaviorRequest> requests = new ArrayList<>();
        final List<BehaviorController.Status> statuses = new ArrayList<>();
        final AtomicInteger compiles = new AtomicInteger();
        final java.util.UUID worldSessionId = java.util.UUID.randomUUID();
        CompletableFuture<BehaviorController.Compiled> compilation = new CompletableFuture<>();
        boolean rejectApply;
        final BehaviorController controller = new BehaviorController(path, document, source -> {
            this.compiles.incrementAndGet();
            return this.compilation;
        }, request -> {
            this.requests.add(request);
            boolean rejected = this.rejectApply && request.action() == APPLY;
            return CompletableFuture.completedFuture(new DebugBehaviorResult(request.requestId(), !rejected,
                    rejected ? "Previous behavior retained" : "OK", "server-runtime", worldSessionId));
        }, worker, Runnable::run, statuses::add);
        Fixture() throws Exception { }
        List<DebugBehaviorRequest.Action> actions() { return requests.stream().map(DebugBehaviorRequest::action).toList(); }
    }

    private static final class QueuedExecutor implements Executor {
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        @Override public void execute(Runnable command) { queue.add(command); }
        void drain() { while (!queue.isEmpty()) queue.remove().run(); }
    }
}
