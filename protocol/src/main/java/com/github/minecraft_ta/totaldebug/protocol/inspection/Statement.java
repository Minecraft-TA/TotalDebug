package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.List;
import java.util.Objects;

/**
 * One line of a diagnosis. {@code facts} lists the evidence as fact paths ({@code aspectId/factKey[/childKey]}).
 * {@code rule} names the behavior that was applied and {@code ruleCode} links to its implementation.
 */
public record Statement(
        String key,
        String text,
        EvidenceKind evidence,
        List<String> facts,
        List<Link> links,
        String rule,
        CodeRef ruleCode
) {
    public Statement {
        Fact.requireKey(key);
        text = Objects.requireNonNull(text, "text");
        Objects.requireNonNull(evidence, "evidence");
        facts = List.copyOf(Objects.requireNonNullElse(facts, List.of()));
        links = List.copyOf(Objects.requireNonNullElse(links, List.of()));
        rule = Objects.requireNonNullElse(rule, "");
    }

    public static Statement of(String key, String text, EvidenceKind evidence, String... facts) {
        return new Statement(key, text, evidence, List.of(facts), List.of(), "", null);
    }

    public Statement withLinks(List<Link> links) {
        return new Statement(this.key, this.text, this.evidence, this.facts, links, this.rule, this.ruleCode);
    }

    public Statement withRule(String rule, CodeRef ruleCode) {
        return new Statement(this.key, this.text, this.evidence, this.facts, this.links, rule, ruleCode);
    }
}
