package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Aspect;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactPaths;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Compares two inspections fact by fact. Facts are matched by their path ({@code aspectId/key[/childKey]}) and
 * compared by canonical value. The diagnosis takes part as {@code diagnosis/...} entries.
 */
public final class InspectionDiff {
    static final String STACK_ASPECT = "total_debug:stack";
    static final String COMPONENTS_ASPECT = "total_debug:components";

    private InspectionDiff() {
    }

    public enum Change {
        ADDED,
        REMOVED,
        CHANGED,
        UNCHANGED
    }

    /**
     * @param ignoreIdentity skip facts that describe where a subject is; use when comparing two different subjects
     * @param includeVolatile include facts that change every tick, such as progress and cooldowns
     */
    public record Options(boolean ignoreIdentity, boolean includeVolatile) {
        /** Compare two different subjects: locations and tick-to-tick values are not differences. */
        public static final Options COMPARE = new Options(true, false);
        /** Compare one subject before and after: everything counts. */
        public static final Options BEFORE_AFTER = new Options(false, true);
    }

    /** One differing fact. {@code left} is absent for an addition, {@code right} for a removal. */
    public record Entry(String path, String group, String label, Change change, Fact left, Fact right) {
        public Entry {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(change, "change");
        }
    }

    /**
     * The result of a comparison. {@code stacking} is present only when both subjects are stacks; it is derived from
     * the vanilla merge rule and never claims that a merge was attempted.
     */
    public record Result(List<Entry> entries, List<Entry> unchanged, List<String> onlyLeft, List<String> onlyRight,
                         String stacking) {
        public Result {
            entries = List.copyOf(entries);
            unchanged = List.copyOf(unchanged);
            onlyLeft = List.copyOf(onlyLeft);
            onlyRight = List.copyOf(onlyRight);
        }

        public boolean identical() {
            return this.entries.isEmpty() && this.onlyLeft.isEmpty() && this.onlyRight.isEmpty();
        }

        public Map<String, Entry> byPath() {
            Map<String, Entry> result = new LinkedHashMap<>();
            for (Entry entry : this.entries) {
                result.put(entry.path(), entry);
            }
            return result;
        }
    }

    private record Located(String group, Fact fact) {
    }

    public static Result compare(Inspection left, Inspection right, Options options) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        Objects.requireNonNull(options, "options");
        Map<String, Located> leftFacts = flatten(left, options);
        Map<String, Located> rightFacts = flatten(right, options);
        List<Entry> entries = new ArrayList<>();
        List<Entry> unchanged = new ArrayList<>();
        for (Map.Entry<String, Located> entry : leftFacts.entrySet()) {
            Located other = rightFacts.get(entry.getKey());
            Fact fact = entry.getValue().fact();
            if (other == null) {
                entries.add(new Entry(entry.getKey(), entry.getValue().group(), fact.label(), Change.REMOVED, fact, null));
            } else if (!fact.canonical().equals(other.fact().canonical())) {
                entries.add(new Entry(entry.getKey(), entry.getValue().group(), fact.label(), Change.CHANGED, fact,
                        other.fact()));
            } else {
                unchanged.add(new Entry(entry.getKey(), entry.getValue().group(), fact.label(), Change.UNCHANGED, fact,
                        other.fact()));
            }
        }
        for (Map.Entry<String, Located> entry : rightFacts.entrySet()) {
            if (!leftFacts.containsKey(entry.getKey())) {
                Fact fact = entry.getValue().fact();
                entries.add(new Entry(entry.getKey(), entry.getValue().group(), fact.label(), Change.ADDED, null, fact));
            }
        }
        Set<String> leftAspects = aspectTitles(left);
        Set<String> rightAspects = aspectTitles(right);
        List<String> onlyLeft = leftAspects.stream().filter(title -> !rightAspects.contains(title)).toList();
        List<String> onlyRight = rightAspects.stream().filter(title -> !leftAspects.contains(title)).toList();
        return new Result(entries, unchanged, onlyLeft, onlyRight, stacking(left, right));
    }

    private static Map<String, Located> flatten(Inspection inspection, Options options) {
        Map<String, Located> facts = new LinkedHashMap<>();
        Diagnosis diagnosis = inspection.diagnosis();
        if (diagnosis != null) {
            facts.put(FactPaths.of(FactPaths.DIAGNOSIS, "state"), new Located("Diagnosis", Fact.builder("state", "State")
                    .value(diagnosis.headline()).canonical(diagnosis.state().name()).build()));
        }
        for (Aspect aspect : inspection.aspects()) {
            if (aspect.failed()) {
                continue;
            }
            for (Fact fact : aspect.facts()) {
                flatten(aspect.id(), aspect.title(), fact, options, facts);
            }
        }
        return facts;
    }

    private static void flatten(String prefix, String group, Fact fact, Options options, Map<String, Located> facts) {
        if (options.ignoreIdentity() && fact.role() == FactRole.IDENTITY
                || !options.includeVolatile() && fact.role() == FactRole.VOLATILE) {
            return;
        }
        String path = prefix + "/" + fact.key();
        facts.put(path, new Located(group, fact));
        for (Fact child : fact.children()) {
            flatten(path, group, child, options, facts);
        }
    }

    private static Set<String> aspectTitles(Inspection inspection) {
        Set<String> titles = new TreeSet<>();
        for (Aspect aspect : inspection.aspects()) {
            titles.add(aspect.title());
        }
        return titles;
    }

    /** The derived stacking verdict for two stacks, or null for other subjects. */
    static String stacking(Inspection left, Inspection right) {
        if (!(left.subject() instanceof SubjectRef.StackRef) || !(right.subject() instanceof SubjectRef.StackRef)) {
            return null;
        }
        String leftItem = factValue(left, STACK_ASPECT, "item");
        String rightItem = factValue(right, STACK_ASPECT, "item");
        if (leftItem == null || rightItem == null || leftItem.equals("Empty") || rightItem.equals("Empty")) {
            return null;
        }
        if (!leftItem.equals(rightItem)) {
            return "Different item types: " + leftItem + " and " + rightItem + ". These stacks cannot merge.";
        }
        List<String> differing = differingComponents(left, right);
        if (!differing.isEmpty()) {
            return "Same item type. Different stored component values: " + String.join(", ", differing)
                    + ". These stacks cannot merge.";
        }
        int[] leftCount = count(factValue(left, STACK_ASPECT, "count"));
        int[] rightCount = count(factValue(right, STACK_ASPECT, "count"));
        if (leftCount == null || rightCount == null) {
            return "Same item type and components.";
        }
        int total = leftCount[0] + rightCount[0];
        return total <= leftCount[1]
                ? "Same item type and components. Together they fit one stack: " + total + " of " + leftCount[1] + "."
                : "Same item type and components. Together they exceed one stack: " + total + " of " + leftCount[1] + ".";
    }

    private static List<String> differingComponents(Inspection left, Inspection right) {
        Map<String, String> leftComponents = components(left);
        Map<String, String> rightComponents = components(right);
        Set<String> types = new TreeSet<>(leftComponents.keySet());
        types.addAll(rightComponents.keySet());
        List<String> differing = new ArrayList<>();
        for (String type : types) {
            if (!Objects.equals(leftComponents.get(type), rightComponents.get(type))) {
                differing.add(type);
            }
        }
        return differing;
    }

    private static Map<String, String> components(Inspection inspection) {
        Map<String, String> components = new LinkedHashMap<>();
        inspection.aspect(COMPONENTS_ASPECT).ifPresent(aspect -> {
            for (Fact fact : aspect.facts()) {
                if (!fact.key().equals("none")) {
                    components.put(fact.label(), fact.tag() + ":" + fact.canonical());
                }
            }
        });
        return components;
    }

    private static String factValue(Inspection inspection, String aspectId, String key) {
        return inspection.aspect(aspectId).flatMap(aspect -> aspect.facts().stream()
                .filter(fact -> fact.key().equals(key)).findFirst()).map(Fact::value).orElse(null);
    }

    private static int[] count(String value) {
        if (value == null) {
            return null;
        }
        String[] parts = value.split(" / ");
        if (parts.length != 2) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
}
