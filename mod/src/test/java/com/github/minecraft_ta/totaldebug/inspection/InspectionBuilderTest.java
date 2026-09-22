package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Aspect;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectionBuilderTest {
    private static final Subject SUBJECT = new Subject(new SubjectRef.ItemType("minecraft:stone"));

    @Test
    void aFailingProviderBecomesAnErrorAspectWithoutLosingOthers() {
        InspectionBuilder builder = new InspectionBuilder(List.of(
                provider("test:first", true, (context, sink) -> sink.aspect("test:first", "First", Presentation.FACTS)
                        .fact(Fact.of("a", "A", "1"))),
                provider("test:broken", true, (context, sink) -> {
                    sink.aspect("test:broken", "Broken", Presentation.FACTS).fact(Fact.of("partial", "P", "x"));
                    throw new IllegalStateException("boom");
                }),
                provider("test:last", true, (context, sink) -> sink.aspect("test:last", "Last", Presentation.FACTS))
        ));

        InspectionBuilder.Result result = builder.build(SUBJECT, context(true, () -> 0L));

        assertEquals(List.of("test:first", "test:broken", "test:last"), ids(result.aspects()));
        Aspect broken = result.aspects().get(1);
        assertTrue(broken.failed());
        assertEquals("IllegalStateException: boom", broken.error());
        assertTrue(broken.facts().isEmpty());
    }

    @Test
    void providersThatDoNotApplyContributeNothing() {
        InspectionBuilder builder = new InspectionBuilder(List.of(
                provider("test:no", false, (context, sink) -> sink.aspect("test:no", "No", Presentation.FACTS))));

        assertTrue(builder.build(SUBJECT, context(true, () -> 0L)).aspects().isEmpty());
    }

    @Test
    void clientCopiesSkipProvidersThatNeedServerState() {
        AspectProvider<Subject> serverOnly = new TestProvider("test:server", true, false,
                (context, sink) -> sink.aspect("test:server", "Server", Presentation.FACTS));

        InspectionBuilder builder = new InspectionBuilder(List.of(serverOnly));

        assertTrue(builder.build(SUBJECT, context(false, () -> 0L)).aspects().isEmpty());
        assertEquals(1, builder.build(SUBJECT, context(true, () -> 0L)).aspects().size());
    }

    @Test
    void providersAfterTheTimeBudgetAreSkippedAndReported() {
        AtomicLong clock = new AtomicLong();
        InspectionBuilder builder = new InspectionBuilder(List.of(
                provider("test:slow", true, (context, sink) -> {
                    sink.aspect("test:slow", "Slow", Presentation.FACTS);
                    clock.addAndGet(InspectionLimits.TIME_BUDGET_NANOS + 1);
                }),
                provider("test:skipped", true, (context, sink) -> sink.aspect("test:skipped", "Skipped",
                        Presentation.FACTS))
        ));

        InspectionBuilder.Result result = builder.build(SUBJECT, context(true, clock::get));

        assertEquals(List.of("test:slow"), ids(result.aspects()));
        assertEquals(Notice.Severity.WARNING, result.notices().getFirst().severity());
        assertTrue(result.notices().getFirst().text().contains("test:skipped"));
    }

    @Test
    void factLimitsCountOmittedFactsAndClipLongValues() {
        InspectionBuilder builder = new InspectionBuilder(List.of(provider("test:many", true, (context, sink) -> {
            InspectionSink.AspectBuilder aspect = sink.aspect("test:many", "Many", Presentation.FACTS);
            for (int index = 0; index < InspectionLimits.MAX_FACTS_PER_ASPECT + 5; index++) {
                aspect.fact(Fact.of("f" + index, "F", index == 0 ? "x".repeat(5_000) : "v"));
            }
        })));

        Aspect aspect = builder.build(SUBJECT, context(true, () -> 0L)).aspects().getFirst();

        assertEquals(InspectionLimits.MAX_FACTS_PER_ASPECT, aspect.facts().size());
        assertEquals(InspectionLimits.MAX_FACTS_PER_ASPECT + 5, aspect.totalFacts());
        assertEquals(InspectionLimits.MAX_VALUE_CHARACTERS, aspect.facts().getFirst().value().length());
        assertTrue(aspect.facts().getFirst().canonical().startsWith("sha1:"));
    }

    @Test
    void theHighestPriorityDiagnosisWins() {
        Diagnosis low = new Diagnosis(Diagnosis.State.IDLE, "low", List.of());
        Diagnosis high = new Diagnosis(Diagnosis.State.BLOCKED, "high", List.of());
        InspectionBuilder builder = new InspectionBuilder(List.of(
                provider("test:a", true, (context, sink) -> sink.diagnosis(1, low)),
                provider("test:b", true, (context, sink) -> sink.diagnosis(5, high)),
                provider("test:c", true, (context, sink) -> sink.diagnosis(3, low))
        ));

        assertEquals(high, builder.build(SUBJECT, context(true, () -> 0L)).diagnosis());
    }

    @Test
    void aFailedProviderContributesNoDiagnosis() {
        InspectionBuilder builder = new InspectionBuilder(List.of(provider("test:a", true, (context, sink) -> {
            sink.diagnosis(1, new Diagnosis(Diagnosis.State.IDLE, "partial", List.of()));
            throw new IllegalArgumentException();
        })));

        assertNull(builder.build(SUBJECT, context(true, () -> 0L)).diagnosis());
    }

    @Test
    void probesStopAtTheLimitAndWhenDisabled() {
        InspectionContext enabled = context(true, () -> 0L);
        for (int index = 0; index < InspectionLimits.MAX_PROBES; index++) {
            assertTrue(enabled.claimProbe());
        }
        assertFalse(enabled.claimProbe());
        assertTrue(enabled.probesExhausted());

        InspectionContext disabled = new InspectionContext(Capture.Side.SERVER, Capture.Authority.AUTHORITATIVE, null,
                false, () -> 0L, InspectionLimits.TIME_BUDGET_NANOS);
        assertFalse(disabled.claimProbe());
        assertFalse(disabled.probesExhausted());
    }

    private static InspectionContext context(boolean authoritative, LongSupplier clock) {
        return new InspectionContext(authoritative ? Capture.Side.SERVER : Capture.Side.CLIENT,
                authoritative ? Capture.Authority.AUTHORITATIVE : Capture.Authority.CLIENT_COPY, null, true, clock,
                InspectionLimits.TIME_BUDGET_NANOS);
    }

    private static List<String> ids(List<Aspect> aspects) {
        return aspects.stream().map(Aspect::id).toList();
    }

    private static AspectProvider<Subject> provider(String id, boolean applies,
                                                    BiConsumer<InspectionContext, InspectionSink> contribution) {
        return new TestProvider(id, applies, true, contribution);
    }

    private record Subject(SubjectRef ref) implements ResolvedSubject {
    }

    private record TestProvider(String id, boolean appliesTo, boolean clientSafe,
                                BiConsumer<InspectionContext, InspectionSink> contribution)
            implements AspectProvider<Subject> {
        @Override
        public Class<Subject> subjectType() {
            return Subject.class;
        }

        @Override
        public boolean applies(Subject subject, InspectionContext context) {
            return this.appliesTo;
        }

        @Override
        public void contribute(Subject subject, InspectionContext context, InspectionSink sink) {
            this.contribution.accept(context, sink);
        }
    }
}
