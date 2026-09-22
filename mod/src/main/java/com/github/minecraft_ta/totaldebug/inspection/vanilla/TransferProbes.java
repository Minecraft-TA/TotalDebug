package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionLimits;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules.InsertOutcome;
import com.github.minecraft_ta.totaldebug.inspection.rules.StackState;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.ArrayList;
import java.util.List;

/**
 * Simulated item transfers that follow NeoForge's {@code VanillaInventoryCodeHooks}. Every call uses copies and the
 * handlers' simulate mode, so nothing is moved.
 */
final class TransferProbes {
    static final String NOT_CHECKED = "not checked: the transfer-check limit was reached";

    private TransferProbes() {
    }

    /** Inserting one item of a candidate into any slot of a target, trying slots in order like the hopper hook. */
    record Insert(StackState candidate, boolean checked, ProbeRules.Summary summary, int acceptingSlot) {
        boolean accepted() {
            return this.checked && this.summary.accepted();
        }

        String describe() {
            return this.checked ? this.summary.describe() : NOT_CHECKED;
        }
    }

    /**
     * Pulling one item from a source into a hopper. {@code item} is the item that could move, or the first item that
     * could not; {@code blocked} explains why it could not.
     */
    record Pull(boolean checked, boolean possible, int sourceSlot, StackState item, ProbeRules.Summary blocked,
                boolean nothingToExtract) {
        String describe() {
            if (!this.checked) {
                return NOT_CHECKED;
            }
            if (this.nothingToExtract) {
                return "nothing can be extracted";
            }
            return this.possible ? "can take " + this.item.name() + " from #" + this.sourceSlot : this.blocked.describe();
        }
    }

    static Insert insert(IItemHandler target, ItemStack candidate, InspectionContext context) {
        StackState state = ItemSummaries.state(candidate.copyWithCount(1), context.registries());
        List<InsertOutcome> outcomes = new ArrayList<>();
        int slots = Math.min(target.getSlots(), InspectionLimits.MAX_SLOTS);
        for (int slot = 0; slot < slots; slot++) {
            if (!context.claimProbe()) {
                return new Insert(state, false, ProbeRules.summarize(outcomes), -1);
            }
            boolean accepted = target.insertItem(slot, candidate.copyWithCount(1), true).isEmpty();
            ItemStack existing = target.getStackInSlot(slot);
            int limit = Math.min(target.getSlotLimit(slot), candidate.getMaxStackSize());
            outcomes.add(ProbeRules.classifySlot(accepted, ItemSummaries.state(existing, context.registries()), state,
                    limit));
            if (accepted) {
                return new Insert(state, true, ProbeRules.summarize(outcomes), slot);
            }
        }
        return new Insert(state, true, ProbeRules.summarize(outcomes), -1);
    }

    /** Mirrors {@code VanillaInventoryCodeHooks.extractHook}: the first extractable item that fits the hopper moves. */
    static Pull pull(IItemHandler source, Container hopper, InspectionContext context) {
        StackState firstBlockedItem = StackState.EMPTY;
        ProbeRules.Summary firstBlocked = ProbeRules.summarize(List.of());
        int firstBlockedSlot = -1;
        boolean extractable = false;
        int slots = Math.min(source.getSlots(), InspectionLimits.MAX_SLOTS);
        for (int slot = 0; slot < slots; slot++) {
            if (!context.claimProbe()) {
                return new Pull(false, false, -1, StackState.EMPTY, firstBlocked, false);
            }
            ItemStack extracted = source.extractItem(slot, 1, true);
            if (extracted.isEmpty()) {
                continue;
            }
            extractable = true;
            StackState item = ItemSummaries.state(extracted, context.registries());
            List<InsertOutcome> outcomes = new ArrayList<>();
            for (int destination = 0; destination < hopper.getContainerSize(); destination++) {
                ItemStack existing = hopper.getItem(destination);
                boolean fits = hopper.canPlaceItem(destination, extracted) && (existing.isEmpty()
                        || existing.getCount() < existing.getMaxStackSize()
                        && existing.getCount() < hopper.getMaxStackSize()
                        && ItemStack.isSameItemSameComponents(extracted, existing));
                int limit = existing.isEmpty()
                        ? hopper.getMaxStackSize()
                        : Math.min(existing.getMaxStackSize(), hopper.getMaxStackSize());
                outcomes.add(ProbeRules.classifySlot(fits, ItemSummaries.state(existing, context.registries()), item,
                        limit));
                if (fits) {
                    return new Pull(true, true, slot, item, ProbeRules.summarize(outcomes), false);
                }
            }
            if (firstBlockedSlot < 0) {
                firstBlockedSlot = slot;
                firstBlockedItem = item;
                firstBlocked = ProbeRules.summarize(outcomes);
            }
        }
        return new Pull(true, false, firstBlockedSlot, firstBlockedItem, firstBlocked, !extractable);
    }

    /** Distinct non-empty stacks in slot order, at most {@code limit}, used as insertion candidates. */
    static List<ItemStack> candidates(List<ItemStack> stacks, int limit) {
        List<ItemStack> candidates = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            boolean seen = false;
            for (ItemStack candidate : candidates) {
                if (ItemStack.isSameItemSameComponents(candidate, stack)) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                candidates.add(stack.copyWithCount(1));
                if (candidates.size() == limit) {
                    break;
                }
            }
        }
        return candidates;
    }
}
