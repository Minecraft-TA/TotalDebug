package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResult;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResultCodec;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * JSON wire codec for inspection results. Encoding trims to a byte budget in a fixed order: the raw object graph,
 * then fact children, then facts. Retained counts stay in the document so viewers can state what was omitted.
 */
public final class InspectionCodec {
    public static final int MAX_WIRE_BYTES = 4 * 1024 * 1024;
    public static final int RAW_BUDGET_BYTES = 1024 * 1024;

    static final int MAX_ASPECTS = 64;
    static final int MAX_FACTS_PER_LIST = 2_048;
    static final int MAX_TOTAL_FACTS = 50_000;
    static final int MAX_FACT_DEPTH = 4;
    static final int MAX_TEXT = 16_384;
    static final int MAX_LINKS = 32;
    static final int MAX_STATEMENTS = 64;
    static final int MAX_NOTICES = 64;

    private static final int[] CHILD_LIMITS = {64, 16, 4, 0};
    private static final int[] FACT_LIMITS = {256, 64, 16, 4, 0};
    private static final String TRIMMED_NOTICE = "Some details were omitted to fit the transfer limit.";
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .registerTypeHierarchyAdapter(SubjectRef.class, new SubjectRefAdapter().nullSafe())
            .create();

    private InspectionCodec() {
    }

    public static Encoded encode(InspectionResult result) {
        return encode(result, MAX_WIRE_BYTES);
    }

    public static Encoded encode(InspectionResult result, int maxBytes) {
        Objects.requireNonNull(result, "result");
        if (maxBytes < 1_024) {
            throw new IllegalArgumentException("Inspection budget must be at least 1024 bytes");
        }
        validate(result);
        Encoded complete = encoded(result);
        if (complete.utf8Bytes() <= maxBytes || result.inspection() == null) {
            return complete.utf8Bytes() <= maxBytes ? complete : failure(maxBytes);
        }

        Inspection inspection = result.inspection();
        if (inspection.raw() != null) {
            inspection = inspection.withRaw(null);
            Encoded withoutRaw = encoded(InspectionResult.ok(inspection.withNotice(Notice.info(
                    "Raw fields were omitted to fit the transfer limit."))));
            if (withoutRaw.utf8Bytes() <= maxBytes) {
                return withoutRaw;
            }
        }
        Inspection trimmed = inspection.withNotice(Notice.info(TRIMMED_NOTICE));
        for (int childLimit : CHILD_LIMITS) {
            Encoded candidate = encoded(InspectionResult.ok(limitFacts(trimmed, Integer.MAX_VALUE, childLimit)));
            if (candidate.utf8Bytes() <= maxBytes) {
                return candidate;
            }
        }
        for (int factLimit : FACT_LIMITS) {
            Encoded candidate = encoded(InspectionResult.ok(limitFacts(trimmed, factLimit, 0)));
            if (candidate.utf8Bytes() <= maxBytes) {
                return candidate;
            }
        }
        return failure(maxBytes);
    }

    public static InspectionResult decode(String json) {
        Objects.requireNonNull(json, "json");
        InspectionResult result;
        try {
            result = GSON.fromJson(json, InspectionResult.class);
        } catch (RuntimeException exception) {
            throw new JsonParseException("Invalid inspection result", exception);
        }
        if (result == null) {
            throw new JsonParseException("Inspection result is null");
        }
        try {
            validate(result);
        } catch (IllegalArgumentException exception) {
            throw new JsonParseException(exception.getMessage(), exception);
        }
        return result;
    }

    /** Trims a raw object graph with the execution-result budget logic. */
    public static ExecutionValue trimRaw(ExecutionValue raw, int maxBytes) {
        if (raw == null) {
            return null;
        }
        return ExecutionResultCodec.encode(ExecutionResult.completed("", raw), maxBytes).result().value();
    }

    /** Checks the structural bounds that both endpoints rely on. */
    public static void validate(InspectionResult result) {
        Objects.requireNonNull(result, "result");
        requireText(result.message(), "message");
        Inspection inspection = result.inspection();
        if (inspection == null) {
            return;
        }
        Identity identity = inspection.identity();
        requireText(identity.title(), "title");
        requireText(identity.typeId(), "type");
        requireText(identity.location(), "location");
        requireLinks(identity.code());
        if (inspection.aspects().size() > MAX_ASPECTS) {
            throw new IllegalArgumentException("Inspection has more than " + MAX_ASPECTS + " aspects");
        }
        if (inspection.notices().size() > MAX_NOTICES) {
            throw new IllegalArgumentException("Inspection has more than " + MAX_NOTICES + " notices");
        }
        for (Notice notice : inspection.notices()) {
            requireText(notice.text(), "notice");
        }
        Set<String> aspectIds = new HashSet<>();
        int[] totalFacts = new int[1];
        for (Aspect aspect : inspection.aspects()) {
            if (!aspectIds.add(aspect.id())) {
                throw new IllegalArgumentException("Duplicate aspect id: " + aspect.id());
            }
            requireText(aspect.title(), "aspect title");
            requireText(aspect.error(), "aspect error");
            requireLinks(aspect.links());
            validateFacts(aspect.facts(), 1, totalFacts);
        }
        Diagnosis diagnosis = inspection.diagnosis();
        if (diagnosis != null) {
            requireText(diagnosis.headline(), "headline");
            if (diagnosis.statements().size() > MAX_STATEMENTS) {
                throw new IllegalArgumentException("Diagnosis has more than " + MAX_STATEMENTS + " statements");
            }
            Set<String> keys = new HashSet<>();
            for (Statement statement : diagnosis.statements()) {
                if (!keys.add(statement.key())) {
                    throw new IllegalArgumentException("Duplicate statement key: " + statement.key());
                }
                requireText(statement.text(), "statement");
                requireText(statement.rule(), "rule");
                requireLinks(statement.links());
                if (statement.facts().size() > MAX_LINKS) {
                    throw new IllegalArgumentException("Statement cites too many facts");
                }
                for (String path : statement.facts()) {
                    if (path == null || path.isEmpty() || path.length() > 512) {
                        throw new IllegalArgumentException("Invalid evidence path");
                    }
                }
            }
        }
        if (inspection.raw() != null) {
            ExecutionResultCodec.validate(inspection.raw());
        }
    }

    private static void validateFacts(List<Fact> facts, int depth, int[] totalFacts) {
        if (facts.isEmpty()) {
            return;
        }
        if (depth > MAX_FACT_DEPTH) {
            throw new IllegalArgumentException("Facts are nested deeper than " + MAX_FACT_DEPTH + " levels");
        }
        if (facts.size() > MAX_FACTS_PER_LIST) {
            throw new IllegalArgumentException("A fact list exceeds " + MAX_FACTS_PER_LIST + " entries");
        }
        Set<String> keys = new HashSet<>();
        for (Fact fact : facts) {
            if (++totalFacts[0] > MAX_TOTAL_FACTS) {
                throw new IllegalArgumentException("Inspection exceeds " + MAX_TOTAL_FACTS + " facts");
            }
            if (!keys.add(fact.key())) {
                throw new IllegalArgumentException("Duplicate fact key: " + fact.key());
            }
            requireText(fact.label(), "label");
            requireText(fact.value(), "value");
            requireText(fact.canonical(), "canonical value");
            requireText(fact.tag(), "tag");
            requireLinks(fact.links());
            validateFacts(fact.children(), depth + 1, totalFacts);
        }
    }

    private static void requireLinks(List<Link> links) {
        if (links.size() > MAX_LINKS) {
            throw new IllegalArgumentException("More than " + MAX_LINKS + " links");
        }
        for (Link link : links) {
            requireText(link.label(), "link label");
        }
    }

    private static void requireText(String text, String name) {
        if (text != null && text.length() > MAX_TEXT) {
            throw new IllegalArgumentException("The " + name + " exceeds " + MAX_TEXT + " characters");
        }
    }

    private static Inspection limitFacts(Inspection inspection, int factLimit, int childLimit) {
        List<Aspect> aspects = new ArrayList<>(inspection.aspects().size());
        for (Aspect aspect : inspection.aspects()) {
            List<Fact> facts = aspect.facts();
            List<Fact> retained = new ArrayList<>(Math.min(facts.size(), factLimit));
            for (int index = 0; index < facts.size() && index < factLimit; index++) {
                retained.add(limitChildren(facts.get(index), childLimit));
            }
            aspects.add(aspect.withFacts(retained, aspect.totalFacts()));
        }
        return inspection.withAspects(aspects);
    }

    private static Fact limitChildren(Fact fact, int childLimit) {
        if (fact.children().isEmpty()) {
            return fact;
        }
        List<Fact> retained = new ArrayList<>(Math.min(fact.children().size(), childLimit));
        for (int index = 0; index < fact.children().size() && index < childLimit; index++) {
            retained.add(limitChildren(fact.children().get(index), childLimit));
        }
        return fact.withChildren(retained, fact.totalChildren());
    }

    private static Encoded encoded(InspectionResult result) {
        String json = GSON.toJson(result);
        return new Encoded(result, json, json.getBytes(StandardCharsets.UTF_8).length);
    }

    private static Encoded failure(int maxBytes) {
        return encoded(InspectionResult.of(InspectionResult.Status.FAILED,
                "The inspection exceeds the transfer limit of " + maxBytes + " bytes."));
    }

    public record Encoded(InspectionResult result, String json, int utf8Bytes) {
        public Encoded {
            Objects.requireNonNull(result, "result");
            Objects.requireNonNull(json, "json");
            if (utf8Bytes < 0) {
                throw new IllegalArgumentException("utf8Bytes must not be negative");
            }
        }
    }

    private static final class SubjectRefAdapter extends TypeAdapter<SubjectRef> {
        @Override
        public void write(JsonWriter out, SubjectRef value) throws IOException {
            out.value(value.format());
        }

        @Override
        public SubjectRef read(JsonReader in) throws IOException {
            try {
                return SubjectRef.parse(in.nextString());
            } catch (IllegalArgumentException exception) {
                throw new JsonParseException(exception.getMessage(), exception);
            }
        }
    }
}
