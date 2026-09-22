package com.github.minecraft_ta.totaldebug.inspection.rules;

/**
 * The furnace output rule, mirroring {@code AbstractFurnaceBlockEntity.canBurn} including NeoForge's stack-size fix.
 */
public final class FurnaceRules {
    private FurnaceRules() {
    }

    public enum OutputAcceptance {
        /** The output slot is empty. */
        EMPTY,
        /** The result merges into the existing output. */
        MERGE,
        /** Same item and components, but the combined count exceeds the stack limit. */
        STACK_LIMIT,
        DIFFERENT_ITEM,
        DIFFERENT_COMPONENTS,
        /** The recipe produces nothing for the current input. */
        NO_RESULT;

        public boolean accepts() {
            return this == EMPTY || this == MERGE;
        }
    }

    public static OutputAcceptance outputAcceptance(StackState output, StackState result, int containerMaxStackSize) {
        if (result.empty()) {
            return OutputAcceptance.NO_RESULT;
        }
        if (output.empty()) {
            return OutputAcceptance.EMPTY;
        }
        if (!output.sameItem(result)) {
            return OutputAcceptance.DIFFERENT_ITEM;
        }
        if (!output.sameItemSameComponents(result)) {
            return OutputAcceptance.DIFFERENT_COMPONENTS;
        }
        long combined = (long) output.count() + result.count();
        boolean fits = combined <= containerMaxStackSize && combined <= output.maxStackSize()
                || combined <= result.maxStackSize();
        return fits ? OutputAcceptance.MERGE : OutputAcceptance.STACK_LIMIT;
    }

    /** The larger of the output's and the result's stack limits, which is what the merge rule tests last. */
    public static int effectiveLimit(StackState output, StackState result, int containerMaxStackSize) {
        return Math.max(Math.min(containerMaxStackSize, output.maxStackSize()), result.maxStackSize());
    }
}
