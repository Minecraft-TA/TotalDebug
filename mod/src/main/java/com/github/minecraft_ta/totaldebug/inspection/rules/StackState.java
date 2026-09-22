package com.github.minecraft_ta.totaldebug.inspection.rules;

import java.util.Objects;

/**
 * The parts of an item stack that transfer rules depend on. {@code componentsKey} is equal for two stacks exactly
 * when their component maps are equal; an empty stack has count zero and an empty item id.
 */
public record StackState(String itemId, String name, int count, int maxStackSize, String componentsKey) {
    public static final StackState EMPTY = new StackState("", "", 0, 0, "");

    public StackState {
        itemId = Objects.requireNonNull(itemId, "itemId");
        name = Objects.requireNonNull(name, "name");
        componentsKey = Objects.requireNonNull(componentsKey, "componentsKey");
        if (count < 0 || maxStackSize < 0) {
            throw new IllegalArgumentException("Counts must not be negative");
        }
    }

    public boolean empty() {
        return this.count == 0;
    }

    public boolean sameItem(StackState other) {
        return !empty() && !other.empty() && this.itemId.equals(other.itemId);
    }

    public boolean sameItemSameComponents(StackState other) {
        return sameItem(other) && this.componentsKey.equals(other.componentsKey);
    }

    /** The display name with its count, or {@code Empty}. */
    public String describe() {
        return empty() ? "Empty" : this.name + " ×" + this.count;
    }
}
