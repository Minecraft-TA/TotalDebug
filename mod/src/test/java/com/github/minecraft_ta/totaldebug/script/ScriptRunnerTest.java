package com.github.minecraft_ta.totaldebug.script;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectIdentity;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.execution.ScriptExecutionEnvironment;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionText;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionStatus;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResult;
import com.github.minecraft_ta.totaldebug.protocol.execution.Fact;
import com.github.minecraft_ta.totaldebug.protocol.execution.FactSection;
import com.github.minecraft_ta.totaldebug.evaluation.InMemoryJavaCompiler;
import com.github.minecraft_ta.totaldebug.protocol.execution.ScriptBytecode;
import com.github.minecraft_ta.totaldebug.tick.TickPhase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ScriptRunnerTest {
    private static final ScriptTargetResolver NO_TARGETS = subject -> {
        throw new IllegalStateException("Tests have no world");
    };

    @Test
    void concurrentCloseDoesNotWaitForTheFirstCallersResultCallback() throws Exception {
        Object serviceMonitor = new Object();
        CountDownLatch compiled = new CountDownLatch(1);
        CountDownLatch closingCallback = new CountDownLatch(1);
        CountDownLatch secondCloseFinished = new CountDownLatch(1);
        ExecutorService worker = Executors.newSingleThreadExecutor(ScriptRunnerTest::daemonThread);
        ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(ScriptRunnerTest::daemonThread);
        try (ScriptRunner runner = new ScriptRunner(
                ScriptRunnerTest.class.getClassLoader(), (phase, task) -> { }, (id, result) -> {
            if (result.status() == ExecutionStatus.COMPILATION_COMPLETED) compiled.countDown();
            if (result.status() == ExecutionStatus.RUN_EXCEPTION) {
                closingCallback.countDown();
                synchronized (serviceMonitor) { }
            }
        }, NO_TARGETS, Duration.ofMillis(50), worker, monitor)) {
            runner.runScript(70, script("ConcurrentCloseFixture", "return 42;"), ScriptExecutionEnvironment.POST_TICK);
            assertTrue(compiled.await(5, TimeUnit.SECONDS));
            worker.submit(() -> { }).get(5, TimeUnit.SECONDS);
            Thread first = daemonThread(runner::close);
            Thread second = daemonThread(() -> {
                runner.close();
                secondCloseFinished.countDown();
            });
            try {
                synchronized (serviceMonitor) {
                    first.start();
                    assertTrue(closingCallback.await(3, TimeUnit.SECONDS));
                    second.start();
                    assertTrue(secondCloseFinished.await(3, TimeUnit.SECONDS), "Second close waited for a result callback");
                }
            } finally {
                first.join(5_000);
                second.join(5_000);
            }
        }
    }

    @Test
    void closingStopsTheLoadingWorker() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor(ScriptRunnerTest::daemonThread);
        ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(ScriptRunnerTest::daemonThread);
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = new ScriptRunner(
                ScriptRunnerTest.class.getClassLoader(), (phase, task) -> { }, statuses, NO_TARGETS,
                Duration.ofMillis(50), worker, monitor)) {
            runner.runScript(71, script("CloseCompilerFixture", "return 42;"), ScriptExecutionEnvironment.THREAD);
            assertEquals(ExecutionStatus.RUN_COMPLETED, statuses.awaitTerminal().type());
        }
        assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS), "Compiler cleanup did not finish");

    }

    @Test
    void targetWithoutASubjectFailsWithAnActionableMessage() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(80, script("NoTargetFixture", "return target();"), ScriptExecutionEnvironment.THREAD);

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertTrue(terminal.error().contains("This run has no target"), terminal.error());
        }
    }

    @Test
    void targetIsResolvedOnlyWhenTheScriptAsksForIt() throws Exception {
        List<SubjectRef> resolved = new CopyOnWriteArrayList<>();
        ScriptTargetResolver targets = subject -> {
            resolved.add(subject);
            throw new IllegalStateException("The chunk containing 1 64 -2 in minecraft:overworld is not loaded");
        };
        SubjectRef subject = SubjectRef.parse("block minecraft:overworld 1 64 -2");
        StatusRecorder unused = new StatusRecorder();
        StatusRecorder asked = new StatusRecorder();
        try (ScriptRunner quiet = runner((phase, task) -> { }, unused, Duration.ofMillis(50), targets);
             ScriptRunner asking = runner((phase, task) -> { }, asked, Duration.ofMillis(50), targets)) {
            quiet.runScript(81, script("UnusedTargetFixture", "return 1;"), ScriptExecutionEnvironment.THREAD,
                    subject);
            assertEquals(ExecutionStatus.RUN_COMPLETED, unused.awaitTerminal().type());
            assertTrue(resolved.isEmpty());

            asking.runScript(82, script("AskedTargetFixture", "return target();"), ScriptExecutionEnvironment.THREAD,
                    subject);
            Status terminal = asked.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertTrue(terminal.error().contains("is not loaded"), terminal.error());
            assertEquals(List.of(subject), resolved);
        }
    }

    @Test
    void theResolvedTargetsIdentityArrivesWithTheResult() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50), occupiedBy(CHEST))) {
            runner.runScript(83, script("IdentityFixture", "target(); return 1;"), ScriptExecutionEnvironment.THREAD,
                    SubjectRef.parse("block minecraft:overworld 1 64 -2"));

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type());
            assertEquals(CHEST, terminal.status().identity());
        }
    }

    @Test
    void aRunForAChangedSubjectFailsBeforeAnyScriptCodeRuns() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50), occupiedBy(CHEST))) {
            runner.runScript(84, script("ChangedSubjectFixture", """
                    facts().section("Furnace").text("Ran", true);
                    return 1;
                    """), ScriptExecutionEnvironment.THREAD, SubjectRef.parse("block minecraft:overworld 1 64 -2"),
                    "minecraft:furnace");

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertEquals("The target changed: block minecraft:overworld 1 64 -2 is now minecraft:chest, "
                    + "not minecraft:furnace", terminal.error());
            assertEquals(List.of(), terminal.status().facts());
            assertEquals(CHEST, terminal.status().identity());
        }
    }

    @Test
    void aRunForAnUnchangedSubjectRuns() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50), occupiedBy(CHEST))) {
            runner.runScript(85, script("UnchangedSubjectFixture", "return 1;"), ScriptExecutionEnvironment.THREAD,
                    SubjectRef.parse("block minecraft:overworld 1 64 -2"), "minecraft:chest");

            assertEquals(ExecutionStatus.RUN_COMPLETED, statuses.awaitTerminal().type());
        }
    }

    private static final SubjectIdentity CHEST = new SubjectIdentity(SubjectIdentity.Kind.BLOCK, "minecraft:chest",
            "Chest", "Minecraft", List.of(), "minecraft:chest");

    /** A resolver whose subject is always occupied by {@code identity}; tests have no world to return. */
    private static ScriptTargetResolver occupiedBy(SubjectIdentity identity) {
        return new ScriptTargetResolver() {
            @Override
            public ScriptTarget resolve(SubjectRef subject) {
                return null;
            }

            @Override
            public SubjectIdentity identify(ScriptTarget target) {
                return identity;
            }
        };
    }

    @Test
    void factsReportedByAScriptArriveWithItsResultEvenWhenItFails() throws Exception {
        StatusRecorder completed = new StatusRecorder();
        StatusRecorder failed = new StatusRecorder();
        try (ScriptRunner first = runner((phase, task) -> { }, completed, Duration.ofMillis(50));
             ScriptRunner second = runner((phase, task) -> { }, failed, Duration.ofMillis(50))) {
            first.runScript(90, script("FactsFixture", """
                    facts().section("Energy").bar("Stored", 1200, 50000, "FE").text("Accepts energy", "Yes");
                    facts().section("Energy").text("Provides energy", "No");
                    return 1;
                    """), ScriptExecutionEnvironment.THREAD);
            second.runScript(91, script("FailingFactsFixture", """
                    facts().section("Partial").text("Read before failing", 1);
                    throw new IllegalStateException("boom");
                    """), ScriptExecutionEnvironment.THREAD);

            assertEquals(List.of(new FactSection("Energy", List.of(
                    Fact.bar("Stored", 1200, 50000, "FE"),
                    Fact.text("Accepts energy", "Yes"),
                    Fact.text("Provides energy", "No")
            ), 3)), completed.awaitTerminal().status().facts());
            Status failure = failed.awaitTerminal();
            assertEquals(ExecutionStatus.RUN_EXCEPTION, failure.type());
            assertEquals(List.of(new FactSection("Partial", List.of(Fact.text("Read before failing", "1")), 1)),
                    failure.status().facts());
        }
    }

    @Test
    void threadRunReturnsLogOutput() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(1, script("ThreadFixture", "logln(\"hello\");"), ScriptExecutionEnvironment.THREAD);

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type(), terminal.error());
            assertEquals("hello" + System.lineSeparator(), terminal.output());
            assertEquals(ExecutionValue.Kind.NULL, terminal.value().kind());
            assertEquals(
                    List.of(ExecutionStatus.COMPILATION_COMPLETED, ExecutionStatus.RUN_COMPLETED),
                    statuses.types()
            );
        }
    }

    @Test
    void threadRunReturnsStructuredResultSeparateFromOutput() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    5,
                    normalEditorValueScript(),
                    ScriptExecutionEnvironment.THREAD
            );

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type());
            assertEquals("observed", terminal.output());
            assertAnswerMap(terminal.value());
        }
    }

    @Test
    void fallThroughSentinelProducesNoResult() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    9,
                    compile("NoResultFixture", """
                    public class NoResultFixture extends com.github.minecraft_ta.totaldebug.script.ScriptProgram {
                        public Object run() {
                            log("done");
                            return noResult();
                        }
                    }
                    """),
                    ScriptExecutionEnvironment.THREAD
            );

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type(), terminal.error());
            assertEquals("done", terminal.output());
            assertNull(terminal.value());
        }
    }

    @Test
    void threadRunReturnsValueFromGeneratedMcpWrapper() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(7, valueReturningScript(), ScriptExecutionEnvironment.THREAD);

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type());
            assertEquals("observed", terminal.output());
            assertAnswerMap(terminal.value());
        }
    }

    @Test
    void snippetCanReadWriteAndInvokePrivateApplicationMembers() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    8,
                    script(
                            "PrivateAccessFixture",
                            """
                            String initial = Boolean.parseBoolean("true") ? "initial" : "unused";
                            var secret = new com.github.minecraft_ta.totaldebug.script.ScriptRunnerTest.SecretFixture(initial);
                            secret.value = "changed";
                            com.github.minecraft_ta.totaldebug.script.ScriptRunnerTest.SecretFixture.prefix = "static";
                            return com.github.minecraft_ta.totaldebug.script.ScriptRunnerTest.SecretFixture
                                    .combineStatic(secret.combine(2));
                            """
                    ),
                    ScriptExecutionEnvironment.THREAD
            );

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type(), terminal.error());
            assertEquals(ExecutionValue.Kind.STRING, terminal.value().kind());
            assertEquals("static:changed:2", terminal.value().value().text());
        }
    }

    @Test
    void oversizedResultRetainsUsefulTopLevelChildren() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    9,
                    script(
                            "WideResultFixture",
                            """
                            var result = new java.util.ArrayList<Object>();
                            String value = "x".repeat(320);
                            for (int outer = 0; outer < 79; outer++) {
                                var nested = new java.util.ArrayList<String>();
                                for (int inner = 0; inner < 64; inner++) {
                                    nested.add(value);
                                }
                                result.add(nested);
                            }
                            return result;
                            """
                    ),
                    ScriptExecutionEnvironment.THREAD
            );

            Status terminal = statuses.awaitTerminal();
            ExecutionValue snapshot = terminal.value();

            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type(), terminal.error());
            assertEquals(79, snapshot.totalChildren());
            assertEquals(79, snapshot.children().size(), "oversize fallback discarded top-level values");
            assertFalse(
                    snapshot.children().getFirst().value().children().isEmpty(),
                    "oversize fallback retained no inspectable nested values"
            );
        }
    }

    @Test
    void failedRunPreservesOutputWrittenBeforeTheException() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        try (ScriptRunner runner = runner((phase, task) -> { }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    6,
                    script(
                            "FailureFixture",
                            "log(\"before failure\"); throw new IllegalStateException(\"boom\");"
                    ),
                    ScriptExecutionEnvironment.THREAD
            );

            Status terminal = statuses.awaitTerminal();

            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertEquals("before failure", terminal.output());
            assertTrue(terminal.error().contains("boom"));
        }
    }

    @Test
    void boundsRenderedFailuresBeforeCreatingTheExecutionResult() {
        StackTraceProbe failure = new StackTraceProbe("x".repeat(1_000));
        failure.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("example.Helper", "invoke", "Helper.java", 12),
                new StackTraceElement("ExampleScript", "run", "ExampleScript.java", 4)
        });

        ExecutionText rendered = ScriptRunner.renderStackTrace(failure, "ExampleScript", 128);

        assertEquals(128, rendered.text().length());
        assertTrue(rendered.text().startsWith(failure.getClass().getName() + ": "));
        assertTrue(rendered.truncated());
        assertTrue(rendered.totalCharacters() > rendered.text().length());
        assertFalse(failure.stackTraceRead);
    }

    @Test
    void tickRunExecutesInlineOnTheDrainingThread() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        AtomicReference<Runnable> scheduled = new AtomicReference<>();
        AtomicReference<TickPhase> phase = new AtomicReference<>();
        try (ScriptRunner runner = runner((scheduledPhase, task) -> {
            phase.set(scheduledPhase);
            scheduled.set(task);
        }, statuses, Duration.ofMillis(50))) {
            runner.runScript(
                    2,
                    script("TickFixture", "log(Thread.currentThread().getName());"),
                    ScriptExecutionEnvironment.PRE_TICK
            );
            statuses.awaitCompilation();

            assertEquals(TickPhase.PRE, phase.get());
            assertNotNull(scheduled.get());
            scheduled.get().run();

            Status terminal = statuses.awaitTerminal();
            assertEquals(ExecutionStatus.RUN_COMPLETED, terminal.type());
            assertEquals(Thread.currentThread().getName(), terminal.output());
        }
    }

    @Test
    void queuedTickRunCanBeCancelledBeforeItStarts() throws Exception {
        StatusRecorder statuses = new StatusRecorder();
        AtomicReference<Runnable> scheduled = new AtomicReference<>();
        try (ScriptRunner runner = runner((phase, task) -> scheduled.set(task), statuses, Duration.ofMillis(50))) {
            runner.runScript(3, script("QueuedFixture", "log(\"ran\");"), ScriptExecutionEnvironment.POST_TICK);
            statuses.awaitCompilation();

            runner.stopScript(3);
            Status terminal = statuses.awaitTerminal();
            scheduled.get().run();

            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertTrue(terminal.error().contains("before execution"));
            assertEquals(2, statuses.types().size());
        }
    }

    @Test
    void stoppingFromTheCompilationCallbackDeliversTheTerminalResultAfterThatCallbackReturns() throws Exception {
        List<String> events = new CopyOnWriteArrayList<>();
        CountDownLatch terminalDelivered = new CountDownLatch(1);
        AtomicReference<ScriptRunner> activeRunner = new AtomicReference<>();
        try (ScriptRunner runner = runner((phase, task) -> { }, (id, result) -> {
            if (result.status() == ExecutionStatus.COMPILATION_COMPLETED) {
                events.add("compilation callback entered");
                activeRunner.get().stopScript(id);
                events.add("compilation callback returned");
            } else {
                events.add(result.status().name());
                terminalDelivered.countDown();
            }
        }, Duration.ofMillis(50))) {
            activeRunner.set(runner);
            runner.runScript(41, script("ReentrantStopFixture", "return null;"), ScriptExecutionEnvironment.POST_TICK);

            assertTrue(terminalDelivered.await(5, TimeUnit.SECONDS));
            assertEquals(List.of("compilation callback entered", "compilation callback returned", "RUN_EXCEPTION"), events);
        }
    }

    @ParameterizedTest
    @EnumSource(ScriptExecutionEnvironment.class)
    void cancellationRemainsPendingUntilTargetCodeActuallyEnds(ScriptExecutionEnvironment environment) throws Exception {
        CancellationFixture.entered = new CountDownLatch(1);
        CancellationFixture.release = new CountDownLatch(1);
        StatusRecorder statuses = new StatusRecorder();
        AtomicReference<Runnable> scheduled = new AtomicReference<>();
        Thread tick = null;
        try (ScriptRunner runner = runner((phase, task) -> scheduled.set(task), statuses, Duration.ofMillis(25))) {
            runner.runScript(61, script("CancellationFixtureScript",
                    "com.github.minecraft_ta.totaldebug.script.ScriptRunnerTest.CancellationFixture.waitForRelease(); log(\"ended\");"), environment);
            statuses.awaitCompilation();
            if (environment != ScriptExecutionEnvironment.THREAD) {
                tick = daemonThread(scheduled.get());
                tick.start();
            }
            assertTrue(CancellationFixture.entered.await(5, TimeUnit.SECONDS));
            runner.stopScript(61);
            runner.stopScript(61);
            assertFalse(statuses.terminal.await(150, TimeUnit.MILLISECONDS), "Stop reported completion while target code was still running");
            assertTrue(runner.isExecutionStarted(61), "The running execution lost its identity");
            assertTrue(statuses.types().contains(ExecutionStatus.CANCELLATION_PENDING));
            if (environment == ScriptExecutionEnvironment.THREAD) {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (statuses.statuses.stream().noneMatch(status -> status.error().contains("Stop timed out"))) {
                    assertTrue(System.nanoTime() < deadline, "Missing nonterminal timeout report");
                    Thread.sleep(1);
                }
            }
            runner.close();
            assertFalse(statuses.terminal.await(25, TimeUnit.MILLISECONDS));
            CancellationFixture.release.countDown();
            Status terminal = statuses.awaitTerminal();
            assertEquals(ExecutionStatus.RUN_EXCEPTION, terminal.type());
            assertEquals("ended", terminal.output());
        } finally {
            CancellationFixture.release.countDown();
            if (tick != null) tick.join(3000);
        }
    }

    public static final class CancellationFixture {
        static CountDownLatch entered;
        static CountDownLatch release;

        public static void waitForRelease() {
            entered.countDown();
            awaitUninterruptibly(release);
        }
    }

    enum StopOperation {
        STOP, DISCONNECT, CLOSE;

        void apply(ScriptRunner runner) {
            switch (this) {
                case STOP -> runner.stopScript(41);
                case DISCONNECT -> runner.stopAll();
                case CLOSE -> runner.close();
            }
        }
    }

    @ParameterizedTest
    @EnumSource(StopOperation.class)
    void lifecycleDoesNotWaitForCompilationCallbackHoldingTheServiceMonitor(StopOperation operation) throws Exception {
        lifecycleDuringCallback(operation, false);
    }

    @ParameterizedTest
    @EnumSource(StopOperation.class)
    void lifecycleDoesNotWaitForTerminalCallbackHoldingTheServiceMonitor(StopOperation operation) throws Exception {
        lifecycleDuringCallback(operation, true);
    }

    private void lifecycleDuringCallback(StopOperation operation, boolean terminalCallback) throws Exception {
        // ClientScriptService enters this same caller-monitor -> runner pattern on stop/disconnect/close.
        Object serviceMonitor = new Object();
        CountDownLatch callbackEntered = new CountDownLatch(1);
        CountDownLatch releaseCallback = new CountDownLatch(1);
        CountDownLatch lifecycleFinished = new CountDownLatch(1);
        CountDownLatch terminalDelivered = new CountDownLatch(1);
        AtomicBoolean abortDelivery = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<ExecutionStatus> statuses = new CopyOnWriteArrayList<>();
        ScriptRunner runner = runner((phase, task) -> { }, (id, result) -> {
            boolean terminal = result.status().terminal();
            if (terminal == terminalCallback) {
                callbackEntered.countDown();
                awaitUninterruptibly(releaseCallback);
            }
            if (abortDelivery.get()) return;
            synchronized (serviceMonitor) {
                statuses.add(result.status());
                if (terminal) terminalDelivered.countDown();
            }
        }, Duration.ofMillis(50));
        Thread stopping = daemonThread(() -> {
            try {
                synchronized (serviceMonitor) {
                    operation.apply(runner);
                }
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                lifecycleFinished.countDown();
            }
        });
        try {
            runner.runScript(41, script("LifecycleFixture", "return null;"),
                    terminalCallback ? ScriptExecutionEnvironment.THREAD : ScriptExecutionEnvironment.POST_TICK);
            assertTrue(callbackEntered.await(5, TimeUnit.SECONDS), "Result callback did not start");
            stopping.start();
            assertTrue(lifecycleFinished.await(3, TimeUnit.SECONDS), "Lifecycle waited for a result callback under the run lock");
            assertNull(failure.get());
            releaseCallback.countDown();
            assertTrue(terminalDelivered.await(3, TimeUnit.SECONDS));
            assertEquals(List.of(ExecutionStatus.COMPILATION_COMPLETED,
                    terminalCallback ? ExecutionStatus.RUN_COMPLETED : ExecutionStatus.RUN_EXCEPTION), statuses);
        } finally {
            // A red test skips entering the caller monitor so its fixture threads can still exit.
            abortDelivery.set(true);
            releaseCallback.countDown();
            stopping.join(3000);
            runner.close();
        }
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        boolean interrupted = false;
        try {
            for (;;) {
                try {
                    if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Callback release timed out");
                    return;
                } catch (InterruptedException ignored) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private static ScriptRunner runner(
            ScriptTickScheduler tickScheduler,
            ExecutionResultSink resultSink,
            Duration grace
    ) {
        return runner(tickScheduler, resultSink, grace, NO_TARGETS);
    }

    private static ScriptRunner runner(
            ScriptTickScheduler tickScheduler,
            ExecutionResultSink resultSink,
            Duration grace,
            ScriptTargetResolver targets
    ) {
        ExecutorService compilerExecutor = Executors.newSingleThreadExecutor(ScriptRunnerTest::daemonThread);
        ScheduledExecutorService stopExecutor = Executors.newSingleThreadScheduledExecutor(ScriptRunnerTest::daemonThread);
        return new ScriptRunner(
                ScriptRunnerTest.class.getClassLoader(),
                tickScheduler,
                resultSink,
                targets,
                grace,
                compilerExecutor,
                stopExecutor
        );
    }

    private static Thread daemonThread(Runnable runnable) {
        Thread thread = new Thread(runnable);
        thread.setDaemon(true);
        return thread;
    }

    private static void awaitExecutionStart(ScriptRunner runner, int scriptId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!runner.isExecutionStarted(scriptId) && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertTrue(runner.isExecutionStarted(scriptId), "script execution did not start");
    }

    private static ScriptBytecode script(String className, String body) {
        return compile(className, """
                public class %s extends com.github.minecraft_ta.totaldebug.script.ScriptProgram {
                    @Override
                    public Object run() throws Throwable {
                        if (Boolean.TRUE.booleanValue()) {
                            %s
                        }
                        return null;
                    }
                }
                """.formatted(className, body));
    }

    private static ScriptBytecode normalEditorValueScript() {
        return compile("ResultFixture", """
                public class ResultFixture extends com.github.minecraft_ta.totaldebug.script.ScriptProgram {
                    @Override
                    public Object run() throws Throwable {
                        log("observed");
                        return java.util.Map.of("answer", 42);
                    }
                }
                """);
    }

    private static ScriptBytecode valueReturningScript() {
        return compile("McpValueFixture", """
                public class McpValueFixture extends com.github.minecraft_ta.totaldebug.script.ScriptProgram {
                    @Override
                    public Object run() throws Throwable {
                        log("observed");
                        return java.util.Map.of("answer", 42);
                    }
                }
                """);
    }

    private static ScriptBytecode compile(String name, String source) {
        try (var compiler = new InMemoryJavaCompiler()) {
            return new ScriptBytecode(name, compiler.compile(source, name, ""));
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private static void assertAnswerMap(ExecutionValue value) {
        assertEquals(ExecutionValue.Kind.MAP, value.kind());
        assertEquals(1, value.children().size());
        ExecutionValue.Child entry = value.children().getFirst();
        assertEquals(ExecutionValue.Kind.STRING, entry.key().kind());
        assertEquals("answer", entry.key().value().text());
        assertEquals(ExecutionValue.Kind.NUMBER, entry.value().kind());
        assertEquals("42", entry.value().value().text());
    }

    public static final class SecretFixture {
        private static String prefix = "initial";
        private String value;

        private SecretFixture(String value) {
            this.value = value;
        }

        private String combine(int suffix) {
            return this.value + ':' + suffix;
        }

        private static String combineStatic(String value) {
            return prefix + ':' + value;
        }
    }

    private static final class StackTraceProbe extends IllegalStateException {
        private boolean stackTraceRead;

        private StackTraceProbe(String message) {
            super(message);
        }

        @Override
        public StackTraceElement[] getStackTrace() {
            this.stackTraceRead = true;
            return super.getStackTrace();
        }
    }

    private record Status(int scriptId, ExecutionResult status) {
        private ExecutionStatus type() {
            return this.status.status();
        }

        private String output() {
            return this.status.logs().text();
        }

        private ExecutionValue value() {
            return this.status.value();
        }

        private String error() {
            return this.status.error().text();
        }
    }

    private static final class StatusRecorder implements ExecutionResultSink {
        private final List<Status> statuses = new CopyOnWriteArrayList<>();
        private final CountDownLatch compilation = new CountDownLatch(1);
        private final CountDownLatch terminal = new CountDownLatch(1);

        @Override
        public void send(int scriptId, ExecutionResult status) {
            this.statuses.add(new Status(scriptId, status));
            if (status.status() == ExecutionStatus.COMPILATION_COMPLETED) {
                this.compilation.countDown();
            } else if (status.status().terminal()) {
                this.terminal.countDown();
            }
        }

        private void awaitCompilation() throws InterruptedException {
            assertTrue(this.compilation.await(10, TimeUnit.SECONDS), "script compilation did not complete");
        }

        private Status awaitTerminal() throws InterruptedException {
            assertTrue(this.terminal.await(10, TimeUnit.SECONDS), "script run did not report a terminal status");
            return this.statuses.getLast();
        }

        private List<ExecutionStatus> types() {
            return this.statuses.stream().map(Status::type).toList();
        }
    }
}
