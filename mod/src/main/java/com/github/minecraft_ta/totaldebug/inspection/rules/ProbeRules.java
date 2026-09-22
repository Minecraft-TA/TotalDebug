package com.github.minecraft_ta.totaldebug.inspection.rules;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Classifies simulated insertions so a rejection can be explained by the target slot's state. */
public final class ProbeRules {
    private ProbeRules() {
    }

    public enum InsertOutcome {
        ACCEPTED,
        /** The slot holds the same item at its limit. */
        FULL,
        DIFFERENT_ITEM,
        DIFFERENT_COMPONENTS,
        /** The slot could hold the item by count and kind, but the target's own rule refuses it. */
        REJECTED_BY_RULE,
        /** The target exposes no slots on this side. */
        NO_SLOTS;

        public String describe() {
            return switch (this) {
                case ACCEPTED -> "accepted";
                case FULL -> "slot full";
                case DIFFERENT_ITEM -> "slot holds a different item";
                case DIFFERENT_COMPONENTS -> "slot holds the same item with different components";
                case REJECTED_BY_RULE -> "refused by the slot's rule";
                case NO_SLOTS -> "no slots exposed";
            };
        }
    }

    /**
     * @param accepted whether a simulated insertion of one item left no remainder
     * @param slotLimit the smaller of the slot's limit and the candidate's maximum stack size
     */
    public static InsertOutcome classifySlot(boolean accepted, StackState target, StackState candidate, int slotLimit) {
        if (accepted) {
            return InsertOutcome.ACCEPTED;
        }
        if (target.empty()) {
            return InsertOutcome.REJECTED_BY_RULE;
        }
        if (!target.sameItem(candidate)) {
            return InsertOutcome.DIFFERENT_ITEM;
        }
        if (!target.sameItemSameComponents(candidate)) {
            return InsertOutcome.DIFFERENT_COMPONENTS;
        }
        if (target.count() >= slotLimit) {
            return InsertOutcome.FULL;
        }
        return InsertOutcome.REJECTED_BY_RULE;
    }

    /** Summarizes per-slot outcomes for one candidate item across a whole target. */
    public static Summary summarize(List<InsertOutcome> slots) {
        Objects.requireNonNull(slots, "slots");
        Map<InsertOutcome, Integer> counts = new EnumMap<>(InsertOutcome.class);
        for (InsertOutcome outcome : slots) {
            counts.merge(outcome, 1, Integer::sum);
        }
        if (slots.isEmpty()) {
            return new Summary(InsertOutcome.NO_SLOTS, counts, 0);
        }
        if (counts.containsKey(InsertOutcome.ACCEPTED)) {
            return new Summary(InsertOutcome.ACCEPTED, counts, slots.size());
        }
        InsertOutcome dominant = null;
        int dominantCount = -1;
        for (InsertOutcome outcome : List.of(InsertOutcome.REJECTED_BY_RULE, InsertOutcome.FULL,
                InsertOutcome.DIFFERENT_COMPONENTS, InsertOutcome.DIFFERENT_ITEM)) {
            int count = counts.getOrDefault(outcome, 0);
            if (count > dominantCount) {
                dominant = outcome;
                dominantCount = count;
            }
        }
        return new Summary(dominant, counts, slots.size());
    }

    public record Summary(InsertOutcome outcome, Map<InsertOutcome, Integer> counts, int slots) {
        public Summary {
            Objects.requireNonNull(outcome, "outcome");
            counts = Map.copyOf(counts);
        }

        public boolean accepted() {
            return this.outcome == InsertOutcome.ACCEPTED;
        }

        /** For example {@code all 5 slots full} or {@code 3 of 5 slots full; 2 hold a different item}. */
        public String describe() {
            if (this.outcome == InsertOutcome.NO_SLOTS) {
                return InsertOutcome.NO_SLOTS.describe();
            }
            if (accepted()) {
                return "accepted";
            }
            int dominant = this.counts.getOrDefault(this.outcome, 0);
            if (dominant == this.slots) {
                return this.slots == 1
                        ? this.outcome.describe()
                        : "all " + this.slots + " slots: " + this.outcome.describe();
            }
            StringBuilder text = new StringBuilder();
            for (Map.Entry<InsertOutcome, Integer> entry : new EnumMap<>(this.counts).entrySet()) {
                if (!text.isEmpty()) {
                    text.append("; ");
                }
                text.append(entry.getValue()).append(" of ").append(this.slots).append(": ")
                        .append(entry.getKey().describe());
            }
            return text.toString();
        }
    }
}
