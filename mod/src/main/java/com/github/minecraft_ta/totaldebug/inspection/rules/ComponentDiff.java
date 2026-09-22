package com.github.minecraft_ta.totaldebug.inspection.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Describes a stack's component patch relative to its item's default components. */
public final class ComponentDiff {
    private ComponentDiff() {
    }

    public enum Change {
        ADDED,
        CHANGED,
        REMOVED
    }

    /**
     * @param defaults the item's default components, as type id to display text
     * @param patch the stack's patch, as type id to its value text, or empty when the stack removes the component
     */
    public static List<Row> diff(Map<String, String> defaults, Map<String, Optional<String>> patch) {
        Objects.requireNonNull(defaults, "defaults");
        Objects.requireNonNull(patch, "patch");
        List<Row> rows = new ArrayList<>(patch.size());
        for (Map.Entry<String, Optional<String>> entry : patch.entrySet()) {
            String type = entry.getKey();
            String defaultValue = defaults.get(type);
            if (entry.getValue().isEmpty()) {
                rows.add(new Row(type, Change.REMOVED, "", defaultValue == null ? "" : defaultValue));
            } else if (defaultValue == null) {
                rows.add(new Row(type, Change.ADDED, entry.getValue().orElseThrow(), ""));
            } else {
                rows.add(new Row(type, Change.CHANGED, entry.getValue().orElseThrow(), defaultValue));
            }
        }
        rows.sort((left, right) -> left.type().compareTo(right.type()));
        return List.copyOf(rows);
    }

    /** Component types whose values differ between two patches of the same item, sorted. */
    public static List<String> differingTypes(Map<String, Optional<String>> left, Map<String, Optional<String>> right) {
        List<String> types = new ArrayList<>();
        for (Map.Entry<String, Optional<String>> entry : left.entrySet()) {
            if (!Objects.equals(entry.getValue(), right.get(entry.getKey()))) {
                types.add(entry.getKey());
            }
        }
        for (String type : right.keySet()) {
            if (!left.containsKey(type)) {
                types.add(type);
            }
        }
        types.sort(String::compareTo);
        return List.copyOf(types);
    }

    public record Row(String type, Change change, String value, String defaultValue) {
        public Row {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(change, "change");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(defaultValue, "defaultValue");
        }
    }
}
