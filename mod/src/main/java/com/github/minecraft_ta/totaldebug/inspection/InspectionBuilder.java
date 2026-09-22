package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Aspect;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs the applicable providers for one subject. Each provider is isolated: a failure replaces its contribution with
 * an error aspect, and providers that would start after the time budget is spent are skipped and reported.
 */
public final class InspectionBuilder {
    private static final Set<String> LOGGED_FAILURES = ConcurrentHashMap.newKeySet();

    private final List<AspectProvider<?>> providers;

    public InspectionBuilder(List<AspectProvider<?>> providers) {
        this.providers = List.copyOf(Objects.requireNonNull(providers, "providers"));
    }

    public Result build(ResolvedSubject subject, InspectionContext context) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(context, "context");
        Collector collector = new Collector();
        List<String> skipped = new ArrayList<>();
        for (AspectProvider<?> provider : this.providers) {
            if (!provider.subjectType().isInstance(subject)
                    || !context.authoritative() && !provider.clientSafe()) {
                continue;
            }
            if (context.timeExhausted()) {
                skipped.add(provider.id());
                continue;
            }
            run(provider, subject, context, collector);
        }
        if (!skipped.isEmpty()) {
            collector.notices.add(Notice.warning("Skipped " + String.join(", ", skipped)
                    + ": the time budget for one inspection was spent."));
        }
        if (context.probesExhausted()) {
            collector.notices.add(Notice.warning("Some transfer checks were not performed: the limit of "
                    + InspectionLimits.MAX_PROBES + " simulated transfers per inspection was reached."));
        } else if (!context.probeTransfersEnabled() && context.authoritative()) {
            collector.notices.add(Notice.info("Transfer checks are disabled by the server configuration."));
        }
        return new Result(List.copyOf(collector.aspects.values()), collector.diagnosis, List.copyOf(collector.notices));
    }

    private static <T extends ResolvedSubject> void run(
            AspectProvider<T> provider,
            ResolvedSubject subject,
            InspectionContext context,
            Collector collector
    ) {
        T typed = provider.subjectType().cast(subject);
        ProviderSink sink = new ProviderSink(provider.id(), collector);
        try {
            if (!provider.applies(typed, context)) {
                return;
            }
            provider.contribute(typed, context, sink);
        } catch (RuntimeException | LinkageError failure) {
            if (LOGGED_FAILURES.add(provider.id())) {
                TotalDebug.LOGGER.warn("Inspection provider {} failed", provider.id(), failure);
            }
            collector.fail(provider.id(), describe(failure));
            return;
        }
        sink.commit();
    }

    static String describe(Throwable failure) {
        String message = failure.getMessage();
        return failure.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }

    public record Result(List<Aspect> aspects, Diagnosis diagnosis, List<Notice> notices) {
        public Result {
            aspects = List.copyOf(aspects);
            notices = List.copyOf(notices);
        }
    }

    private static final class Collector {
        private final Map<String, Aspect> aspects = new LinkedHashMap<>();
        private final List<Notice> notices = new ArrayList<>();
        private Diagnosis diagnosis;
        private int diagnosisPriority = Integer.MIN_VALUE;
        private boolean aspectLimitReported;

        private void add(Aspect aspect) {
            if (this.aspects.size() >= InspectionLimits.MAX_ASPECTS) {
                if (!this.aspectLimitReported) {
                    this.aspectLimitReported = true;
                    this.notices.add(Notice.warning("Only the first " + InspectionLimits.MAX_ASPECTS
                            + " aspects are shown."));
                }
                return;
            }
            this.aspects.put(aspect.id(), aspect);
        }

        private void fail(String providerId, String error) {
            this.aspects.remove(providerId);
            add(Aspect.failed(providerId, providerId, providerId, error));
        }
    }

    private static final class ProviderSink implements InspectionSink {
        private final String providerId;
        private final Collector collector;
        private final Map<String, Builder> aspects = new LinkedHashMap<>();
        private final List<Notice> notices = new ArrayList<>();
        private Diagnosis diagnosis;
        private int priority = Integer.MIN_VALUE;

        private ProviderSink(String providerId, Collector collector) {
            this.providerId = providerId;
            this.collector = collector;
        }

        @Override
        public AspectBuilder aspect(String id, String title, Presentation presentation) {
            if (this.aspects.containsKey(id) || this.collector.aspects.containsKey(id)) {
                throw new IllegalStateException("Aspect " + id + " was already contributed");
            }
            Builder builder = new Builder(id, title, presentation, this.providerId);
            this.aspects.put(id, builder);
            return builder;
        }

        @Override
        public void diagnosis(int priority, Diagnosis diagnosis) {
            Objects.requireNonNull(diagnosis, "diagnosis");
            if (this.diagnosis == null || priority > this.priority) {
                this.diagnosis = diagnosis;
                this.priority = priority;
            }
        }

        @Override
        public void notice(Notice notice) {
            this.notices.add(Objects.requireNonNull(notice, "notice"));
        }

        private void commit() {
            for (Builder builder : this.aspects.values()) {
                this.collector.add(builder.build());
            }
            this.collector.notices.addAll(this.notices);
            if (this.diagnosis != null && (this.collector.diagnosis == null
                    || this.priority > this.collector.diagnosisPriority)) {
                this.collector.diagnosis = this.diagnosis;
                this.collector.diagnosisPriority = this.priority;
            }
        }
    }

    private static final class Builder implements InspectionSink.AspectBuilder {
        private final String id;
        private final String title;
        private final Presentation presentation;
        private final String providerId;
        private final List<Fact> facts = new ArrayList<>();
        private final List<Link> links = new ArrayList<>();
        private int omitted;

        private Builder(String id, String title, Presentation presentation, String providerId) {
            this.id = id;
            this.title = title;
            this.presentation = presentation;
            this.providerId = providerId;
        }

        @Override
        public InspectionSink.AspectBuilder fact(Fact fact) {
            Objects.requireNonNull(fact, "fact");
            if (this.facts.size() >= InspectionLimits.MAX_FACTS_PER_ASPECT) {
                this.omitted++;
            } else {
                this.facts.add(bounded(fact));
            }
            return this;
        }

        @Override
        public InspectionSink.AspectBuilder link(Link link) {
            this.links.add(Objects.requireNonNull(link, "link"));
            return this;
        }

        @Override
        public InspectionSink.AspectBuilder omitted(int count) {
            if (count < 0) {
                throw new IllegalArgumentException("count must not be negative");
            }
            this.omitted += count;
            return this;
        }

        private Aspect build() {
            return new Aspect(this.id, this.title, this.presentation, this.providerId, this.facts,
                    this.facts.size() + this.omitted, this.links, "");
        }

        private static Fact bounded(Fact fact) {
            List<Fact> children = fact.children();
            List<Fact> retained = new ArrayList<>(Math.min(children.size(), InspectionLimits.MAX_CHILDREN_PER_FACT));
            for (int index = 0; index < children.size() && index < InspectionLimits.MAX_CHILDREN_PER_FACT; index++) {
                retained.add(bounded(children.get(index)));
            }
            String value = InspectionLimits.clip(fact.value());
            String canonical = fact.canonical().length() > InspectionLimits.MAX_VALUE_CHARACTERS
                    ? Digests.sha1(fact.canonical())
                    : fact.canonical();
            return new Fact(fact.key(), InspectionLimits.clip(fact.label()), value, canonical, fact.evidence(),
                    fact.role(), fact.tone(), fact.tag(), fact.links(), retained, fact.totalChildren());
        }
    }
}
