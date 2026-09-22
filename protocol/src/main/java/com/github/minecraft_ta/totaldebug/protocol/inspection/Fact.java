package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One labeled piece of information. {@code key} is stable across captures so inspections can be compared;
 * {@code canonical} is the comparison value and {@code value} the display text.
 */
public record Fact(
        String key,
        String label,
        String value,
        String canonical,
        EvidenceKind evidence,
        FactRole role,
        Tone tone,
        String tag,
        List<Link> links,
        List<Fact> children,
        int totalChildren
) {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.:#+-]{1,160}");

    public Fact {
        requireKey(key);
        label = Objects.requireNonNull(label, "label");
        value = Objects.requireNonNullElse(value, "");
        canonical = Objects.requireNonNullElse(canonical, value);
        evidence = Objects.requireNonNullElse(evidence, EvidenceKind.CURRENT_FACT);
        role = Objects.requireNonNullElse(role, FactRole.STATE);
        tone = Objects.requireNonNullElse(tone, Tone.NEUTRAL);
        tag = Objects.requireNonNullElse(tag, "");
        links = List.copyOf(Objects.requireNonNullElse(links, List.of()));
        children = List.copyOf(Objects.requireNonNullElse(children, List.of()));
        if (totalChildren < children.size()) {
            throw new IllegalArgumentException("totalChildren must cover the retained children");
        }
    }

    static void requireKey(String key) {
        if (!validKey(key)) {
            throw new IllegalArgumentException("Invalid fact key: " + key);
        }
    }

    public static boolean validKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    public static Builder builder(String key, String label) {
        return new Builder(key, label);
    }

    public static Fact of(String key, String label, String value) {
        return builder(key, label).value(value).build();
    }

    public boolean truncated() {
        return this.totalChildren > this.children.size();
    }

    public Fact withChildren(List<Fact> retained, int total) {
        return new Fact(this.key, this.label, this.value, this.canonical, this.evidence, this.role, this.tone,
                this.tag, this.links, retained, total);
    }

    public static final class Builder {
        private final String key;
        private final String label;
        private String value = "";
        private String canonical;
        private EvidenceKind evidence = EvidenceKind.CURRENT_FACT;
        private FactRole role = FactRole.STATE;
        private Tone tone = Tone.NEUTRAL;
        private String tag = "";
        private final List<Link> links = new ArrayList<>();
        private final List<Fact> children = new ArrayList<>();
        private int omittedChildren;

        private Builder(String key, String label) {
            this.key = key;
            this.label = label;
        }

        public Builder value(String value) {
            this.value = Objects.requireNonNullElse(value, "");
            return this;
        }

        public Builder canonical(String canonical) {
            this.canonical = canonical;
            return this;
        }

        public Builder evidence(EvidenceKind evidence) {
            this.evidence = Objects.requireNonNull(evidence, "evidence");
            return this;
        }

        public Builder role(FactRole role) {
            this.role = Objects.requireNonNull(role, "role");
            return this;
        }

        public Builder tone(Tone tone) {
            this.tone = Objects.requireNonNull(tone, "tone");
            return this;
        }

        public Builder tag(String tag) {
            this.tag = Objects.requireNonNullElse(tag, "");
            return this;
        }

        public Builder link(Link link) {
            this.links.add(Objects.requireNonNull(link, "link"));
            return this;
        }

        public Builder child(Fact child) {
            this.children.add(Objects.requireNonNull(child, "child"));
            return this;
        }

        public Builder omittedChildren(int omitted) {
            if (omitted < 0) {
                throw new IllegalArgumentException("omitted must not be negative");
            }
            this.omittedChildren = omitted;
            return this;
        }

        public Fact build() {
            return new Fact(this.key, this.label, this.value, this.canonical, this.evidence, this.role, this.tone,
                    this.tag, this.links, this.children, this.children.size() + this.omittedChildren);
        }
    }
}
