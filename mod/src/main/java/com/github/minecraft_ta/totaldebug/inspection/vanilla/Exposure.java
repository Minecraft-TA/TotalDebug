package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionLimits;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.inspection.LootGuard;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.function.IntSupplier;
import net.minecraft.world.Container;

/**
 * What a block exposes to automation on one side: item, fluid and energy capabilities, with simulated transfer
 * checks. Capabilities are only queried for loaded positions whose loot has been generated.
 */
final class Exposure {
    static final String INTERNAL = "internal";
    private static final int MAX_CANDIDATES = 4;
    private static final int MAX_LISTED_SLOTS = 6;

    private Exposure() {
    }

    static IItemHandler items(Level level, BlockPos pos, Direction side) {
        return LootGuard.blocksReads(level, pos) ? null : level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
    }

    static IFluidHandler fluids(Level level, BlockPos pos, Direction side) {
        return LootGuard.blocksReads(level, pos) ? null : level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
    }

    static IEnergyStorage energy(Level level, BlockPos pos, Direction side) {
        return LootGuard.blocksReads(level, pos) ? null : level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side);
    }

    static boolean exposesAnything(Level level, BlockPos pos, Direction side) {
        return items(level, pos, side) != null || fluids(level, pos, side) != null || energy(level, pos, side) != null;
    }

    static String key(Direction side) {
        return side == null ? INTERNAL : Locations.sideName(side);
    }

    static String label(Direction side) {
        if (side == null) {
            return "Internal (no side)";
        }
        String name = Locations.sideName(side);
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /**
     * The exposure fact for one side, or empty when the side exposes nothing. {@code probe} enables simulated
     * transfers; they are skipped for a neighbor's opposite face, which is shown for reference only.
     */
    static Optional<Fact> face(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, Direction side,
                               InspectionContext context, boolean probe, Link faceLink) {
        IItemHandler items = items(level, pos, side);
        IFluidHandler fluids = fluids(level, pos, side);
        IEnergyStorage energy = energy(level, pos, side);
        if (items == null && fluids == null && energy == null) {
            return Optional.empty();
        }
        Fact.Builder face = Fact.builder(key(side), label(side));
        StringJoiner summary = new StringJoiner(" · ");
        if (items != null) {
            Fact itemFact = items(items, blockEntity, side, context, probe);
            face.child(itemFact);
            summary.add("Items: " + itemFact.value());
        }
        if (fluids != null) {
            Fact fluidFact = fluids(fluids, context, probe);
            face.child(fluidFact);
            summary.add("Fluids: " + fluidFact.value());
        }
        if (energy != null) {
            Fact energyFact = energy(energy, context, probe);
            face.child(energyFact);
            summary.add("Energy: " + energyFact.value());
        }
        face.value(summary.toString());
        if (faceLink != null) {
            face.link(faceLink);
        }
        return Optional.of(face.build());
    }

    private static Fact items(IItemHandler handler, BlockEntity blockEntity, Direction side, InspectionContext context,
                              boolean probe) {
        int slots = Math.min(handler.getSlots(), InspectionLimits.MAX_SLOTS);
        StringJoiner listed = new StringJoiner(", ");
        StringJoiner canonical = new StringJoiner(",", "slots:", "");
        List<ItemStack> contents = new ArrayList<>(slots);
        for (int slot = 0; slot < slots; slot++) {
            int internal = internalSlot(blockEntity, side, slot);
            if (slot < MAX_LISTED_SLOTS) {
                listed.add(internal < 0 ? "#" + slot : SlotLabels.label(blockEntity, internal));
            }
            canonical.add(Integer.toString(internal));
            contents.add(handler.getStackInSlot(slot));
        }
        String value = handler.getSlots() + (handler.getSlots() == 1 ? " slot" : " slots")
                + (slots == 0 ? "" : ": " + listed + (handler.getSlots() > MAX_LISTED_SLOTS ? ", …" : ""));
        Fact.Builder fact = Fact.builder("items", "Items").value(value).canonical(canonical.toString());
        if (!probe) {
            return fact.build();
        }
        fact.child(extract(handler, blockEntity, side, slots, context));
        Fact.Builder insert = Fact.builder("insert", "Insert").evidence(EvidenceKind.DERIVED_RESULT);
        List<ItemStack> candidates = TransferProbes.candidates(contents, MAX_CANDIDATES);
        if (candidates.isEmpty()) {
            insert.value("No item to test: the exposed slots are empty").tone(Tone.MUTED);
        } else {
            int accepted = 0;
            for (int index = 0; index < candidates.size(); index++) {
                TransferProbes.Insert result = TransferProbes.insert(handler, candidates.get(index), context);
                if (result.accepted()) {
                    accepted++;
                }
                insert.child(Fact.builder("item." + index, result.candidate().name())
                        .value(result.accepted()
                                ? "accepted into " + slotLabel(blockEntity, side, result.acceptingSlot())
                                : result.describe())
                        .canonical(result.candidate().itemId() + ":" + (result.checked() ? result.summary().outcome() : "UNCHECKED"))
                        .evidence(EvidenceKind.DERIVED_RESULT)
                        .tone(!result.checked() ? Tone.MUTED : result.accepted() ? Tone.POSITIVE : Tone.NEGATIVE)
                        .build());
            }
            insert.value(accepted + " of " + candidates.size() + " present items accepted");
        }
        return fact.child(insert.build()).build();
    }

    private static Fact extract(IItemHandler handler, BlockEntity blockEntity, Direction side, int slots,
                                InspectionContext context) {
        Fact.Builder extract = Fact.builder("extract", "Extract").evidence(EvidenceKind.DERIVED_RESULT);
        for (int slot = 0; slot < slots; slot++) {
            if (!context.claimProbe()) {
                return extract.value(TransferProbes.NOT_CHECKED).tone(Tone.MUTED).build();
            }
            ItemStack extracted = handler.extractItem(slot, 1, true);
            if (!extracted.isEmpty()) {
                int internal = internalSlot(blockEntity, side, slot);
                return extract.value(ItemSummaries.name(extracted) + " from " + slotLabel(blockEntity, side, slot))
                        .canonical(ItemSummaries.itemId(extracted.getItem()) + "@" + internal)
                        .tone(Tone.POSITIVE).build();
            }
        }
        return extract.value("Nothing to extract").canonical("none").tone(Tone.MUTED).build();
    }

    private static Fact fluids(IFluidHandler handler, InspectionContext context, boolean probe) {
        int tanks = Math.min(handler.getTanks(), InspectionLimits.MAX_SLOTS);
        Fact.Builder fact = Fact.builder("fluids", "Fluids")
                .value(handler.getTanks() + (handler.getTanks() == 1 ? " tank" : " tanks"));
        List<FluidStack> present = new ArrayList<>();
        for (int tank = 0; tank < tanks && tank < InspectionLimits.MAX_CHILDREN_PER_FACT - 2; tank++) {
            FluidStack fluid = handler.getFluidInTank(tank);
            int capacity = handler.getTankCapacity(tank);
            fact.child(Fact.builder("tank." + tank, "Tank " + tank)
                    .value((fluid.isEmpty() ? "Empty" : fluid.getHoverName().getString() + " " + fluid.getAmount())
                            + " / " + capacity + " mB")
                    .tone(fluid.isEmpty() ? Tone.MUTED : Tone.NEUTRAL)
                    .build());
            if (!fluid.isEmpty()) {
                present.add(fluid);
            }
        }
        if (!probe) {
            return fact.build();
        }
        Fact.Builder drain = Fact.builder("drain", "Drain").evidence(EvidenceKind.DERIVED_RESULT);
        if (context.claimProbe()) {
            FluidStack drained = handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
            drain.value(drained.isEmpty() ? "Nothing can be drained"
                            : drained.getHoverName().getString() + " " + drained.getAmount() + " mB")
                    .tone(drained.isEmpty() ? Tone.MUTED : Tone.POSITIVE);
        } else {
            drain.value(TransferProbes.NOT_CHECKED).tone(Tone.MUTED);
        }
        fact.child(drain.build());
        if (!present.isEmpty()) {
            FluidStack sample = present.getFirst();
            Fact.Builder fill = Fact.builder("fill", "Fill with " + sample.getHoverName().getString())
                    .evidence(EvidenceKind.DERIVED_RESULT);
            if (context.claimProbe()) {
                int accepted = handler.fill(sample.copyWithAmount(1_000), IFluidHandler.FluidAction.SIMULATE);
                fill.value(accepted > 0 ? "Accepts " + accepted + " of 1000 mB" : "Refused")
                        .tone(accepted > 0 ? Tone.POSITIVE : Tone.NEGATIVE);
            } else {
                fill.value(TransferProbes.NOT_CHECKED).tone(Tone.MUTED);
            }
            fact.child(fill.build());
        }
        return fact.build();
    }

    private static Fact energy(IEnergyStorage storage, InspectionContext context, boolean probe) {
        Fact.Builder fact = Fact.builder("energy", "Energy")
                .value(storage.getEnergyStored() + " / " + storage.getMaxEnergyStored() + " FE");
        if (!probe) {
            return fact.build();
        }
        fact.child(energyProbe("receive", "Receive", storage.canReceive(), context,
                () -> storage.receiveEnergy(1, true)));
        fact.child(energyProbe("extract", "Extract", storage.canExtract(), context,
                () -> storage.extractEnergy(1, true)));
        return fact.build();
    }

    private static Fact energyProbe(String key, String label, boolean allowed, InspectionContext context,
                                    IntSupplier simulate) {
        Fact.Builder fact = Fact.builder(key, label).evidence(EvidenceKind.DERIVED_RESULT);
        if (!allowed) {
            return fact.value("Not allowed on this side").tone(Tone.NEGATIVE).build();
        }
        if (!context.claimProbe()) {
            return fact.value(TransferProbes.NOT_CHECKED).tone(Tone.MUTED).build();
        }
        int moved = simulate.getAsInt();
        return fact.value(moved > 0 ? "Allowed now" : "Allowed, but nothing would move now")
                .tone(moved > 0 ? Tone.POSITIVE : Tone.MUTED).build();
    }

    /** The internal slot's label for a handler slot, or the handler slot number when the mapping is unknown. */
    static String slotLabel(BlockEntity blockEntity, Direction side, int handlerSlot) {
        int internal = internalSlot(blockEntity, side, handlerSlot);
        return internal < 0 ? "#" + handlerSlot : SlotLabels.label(blockEntity, internal);
    }

    /** Maps a handler slot to the block entity's internal slot, or -1 when the mapping is unknown. */
    static int internalSlot(BlockEntity blockEntity, Direction side, int handlerSlot) {
        if (side != null && blockEntity instanceof WorldlyContainer worldly) {
            int[] slots = worldly.getSlotsForFace(side);
            return handlerSlot < slots.length ? slots[handlerSlot] : -1;
        }
        return blockEntity instanceof Container ? handlerSlot : -1;
    }
}
