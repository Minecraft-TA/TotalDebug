package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One captured explanation of a subject. {@code diagnosis} and {@code raw} are optional. */
public record Inspection(
        SubjectRef subject,
        Identity identity,
        Capture capture,
        Diagnosis diagnosis,
        List<Aspect> aspects,
        List<Notice> notices,
        ExecutionValue raw
) {
    public Inspection {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(capture, "capture");
        aspects = List.copyOf(Objects.requireNonNullElse(aspects, List.of()));
        notices = List.copyOf(Objects.requireNonNullElse(notices, List.of()));
    }

    public Optional<Aspect> aspect(String id) {
        for (Aspect aspect : this.aspects) {
            if (aspect.id().equals(id)) {
                return Optional.of(aspect);
            }
        }
        return Optional.empty();
    }

    public Inspection withAspects(List<Aspect> aspects) {
        return new Inspection(this.subject, this.identity, this.capture, this.diagnosis, aspects, this.notices,
                this.raw);
    }

    public Inspection withRaw(ExecutionValue raw) {
        return new Inspection(this.subject, this.identity, this.capture, this.diagnosis, this.aspects, this.notices,
                raw);
    }

    public Inspection withNotice(Notice notice) {
        List<Notice> updated = new ArrayList<>(this.notices);
        updated.add(Objects.requireNonNull(notice, "notice"));
        return new Inspection(this.subject, this.identity, this.capture, this.diagnosis, this.aspects, updated,
                this.raw);
    }
}
