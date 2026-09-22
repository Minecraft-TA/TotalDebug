package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.List;
import java.util.Objects;

/**
 * One facet of a subject, contributed by one provider. An aspect exists only when it applies to the subject;
 * a failing provider yields an aspect with an {@code error} instead of failing the whole inspection.
 */
public record Aspect(
        String id,
        String title,
        Presentation presentation,
        String providerId,
        List<Fact> facts,
        int totalFacts,
        List<Link> links,
        String error
) {
    public Aspect {
        Fact.requireKey(id);
        title = Objects.requireNonNull(title, "title");
        presentation = Objects.requireNonNullElse(presentation, Presentation.FACTS);
        providerId = Objects.requireNonNullElse(providerId, "");
        facts = List.copyOf(Objects.requireNonNullElse(facts, List.of()));
        links = List.copyOf(Objects.requireNonNullElse(links, List.of()));
        error = Objects.requireNonNullElse(error, "");
        if (totalFacts < facts.size()) {
            throw new IllegalArgumentException("totalFacts must cover the retained facts");
        }
    }

    public static Aspect failed(String id, String title, String providerId, String error) {
        return new Aspect(id, title, Presentation.FACTS, providerId, List.of(), 0, List.of(), error);
    }

    public boolean failed() {
        return !this.error.isEmpty();
    }

    public boolean truncated() {
        return this.totalFacts > this.facts.size();
    }

    public Aspect withFacts(List<Fact> retained, int total) {
        return new Aspect(this.id, this.title, this.presentation, this.providerId, retained, total, this.links,
                this.error);
    }
}
