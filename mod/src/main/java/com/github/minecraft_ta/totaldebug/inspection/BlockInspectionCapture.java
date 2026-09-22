package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockInspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.ArrayList;
import java.util.LinkedHashMap;

/**
 * Read on the owning level thread. Capability simulation and arbitrary field walks are
 * intentionally absent.
 */
public final class BlockInspectionCapture {
    private BlockInspectionCapture() {}

    public static InspectionResult capture(
            Level level, InspectionRequest request, boolean authoritative, String notice) {
        var target = request.target();
        var pos = new BlockPos(target.x(), target.y(), target.z());
        if (level == null || !level.dimension().location().toString().equals(target.dimension()))
            return InspectionResult.failed(
                    request.id(), "The selected world is no longer available");
        if (!level.isLoaded(pos))
            return InspectionResult.failed(request.id(), "The selected chunk is not loaded");
        try {
            var state = level.getBlockState(pos);
            if (state.isAir())
                return InspectionResult.failed(request.id(), "There is no block at this position");
            var block = state.getBlock();
            var entity = level.getBlockEntity(pos);
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            String namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
            String mod =
                    ModList.get()
                            .getModContainerById(namespace)
                            .map(value -> value.getModInfo().getDisplayName())
                            .orElse(namespace);
            var properties = new LinkedHashMap<String, String>();
            state.getValues()
                    .forEach((key, value) -> properties.put(key.getName(), value.toString()));
            var code = new ArrayList<BlockInspection.CodeLink>();
            code.add(new BlockInspection.CodeLink("Block", block.getClass().getName()));
            if (entity != null)
                code.add(new BlockInspection.CodeLink("Block entity", entity.getClass().getName()));
            var notices = new ArrayList<String>();
            if (!notice.isBlank()) notices.add(notice);
            var slots = new ArrayList<BlockInspection.Slot>();
            var tanks = new ArrayList<BlockInspection.Tank>();
            BlockInspection.Energy energy = null;
            int totalSlots = -1;
            Direction side =
                    target.face() == BlockTarget.Face.UNSIDED
                            ? null
                            : Direction.valueOf(target.face().name());
            String guard = inventoryGuard(level, pos);
            if (guard != null) notices.add(guard);
            else {
                try {
                    var items =
                            level.getCapability(
                                    Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
                    if (items != null) {
                        totalSlots = Math.max(0, items.getSlots());
                        code.add(
                                new BlockInspection.CodeLink(
                                        "Item handler", items.getClass().getName()));
                        for (int slot = 0;
                                slot < Math.min(totalSlots, BlockInspection.MAX_SLOTS);
                                slot++) {
                            var stack = items.getStackInSlot(slot);
                            slots.add(
                                    new BlockInspection.Slot(
                                            slot,
                                            BuiltInRegistries.ITEM
                                                    .getKey(stack.getItem())
                                                    .toString(),
                                            stack.isEmpty()
                                                    ? "Empty"
                                                    : shortText(stack.getHoverName().getString()),
                                            Math.max(0, stack.getCount()),
                                            Math.max(0, items.getSlotLimit(slot))));
                        }
                        if (totalSlots > slots.size())
                            notices.add(
                                    "Showing the first "
                                            + slots.size()
                                            + " of "
                                            + totalSlots
                                            + " slots");
                    }
                } catch (RuntimeException failure) {
                    totalSlots = -1;
                    slots.clear();
                    notices.add("Item storage could not be read: " + describe(failure));
                }
                try {
                    var fluids =
                            level.getCapability(
                                    Capabilities.FluidHandler.BLOCK, pos, state, entity, side);
                    if (fluids != null) {
                        code.add(
                                new BlockInspection.CodeLink(
                                        "Fluid handler", fluids.getClass().getName()));
                        int total = Math.max(0, fluids.getTanks());
                        for (int tank = 0;
                                tank < Math.min(total, BlockInspection.MAX_TANKS);
                                tank++) {
                            var fluid = fluids.getFluidInTank(tank);
                            tanks.add(
                                    new BlockInspection.Tank(
                                            BuiltInRegistries.FLUID
                                                    .getKey(fluid.getFluid())
                                                    .toString(),
                                            fluid.isEmpty()
                                                    ? "Empty"
                                                    : shortText(fluid.getHoverName().getString()),
                                            Math.max(0, fluid.getAmount()),
                                            Math.max(0, fluids.getTankCapacity(tank))));
                        }
                        if (total > tanks.size())
                            notices.add(
                                    "Showing the first "
                                            + tanks.size()
                                            + " of "
                                            + total
                                            + " tanks");
                    }
                } catch (RuntimeException failure) {
                    tanks.clear();
                    notices.add("Fluid storage could not be read: " + describe(failure));
                }
                try {
                    var storage =
                            level.getCapability(
                                    Capabilities.EnergyStorage.BLOCK, pos, state, entity, side);
                    if (storage != null) {
                        code.add(
                                new BlockInspection.CodeLink(
                                        "Energy handler", storage.getClass().getName()));
                        energy =
                                new BlockInspection.Energy(
                                        Math.max(0, storage.getEnergyStored()),
                                        Math.max(0, storage.getMaxEnergyStored()),
                                        storage.canReceive(),
                                        storage.canExtract());
                    }
                } catch (RuntimeException failure) {
                    notices.add("Energy storage could not be read: " + describe(failure));
                }
            }
            return new InspectionResult(
                    request.id(),
                    new BlockInspection(
                            target,
                            shortText(block.getName().getString()),
                            id,
                            mod,
                            authoritative,
                            System.currentTimeMillis(),
                            level.getGameTime(),
                            properties,
                            code,
                            totalSlots,
                            slots,
                            tanks,
                            energy,
                            notices),
                    "");
        } catch (RuntimeException failure) {
            return InspectionResult.failed(
                    request.id(), "Unable to inspect block: " + describe(failure));
        }
    }

    private static String inventoryGuard(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity loot
                && loot.getLootTable() != null)
            return "Loot has not been generated; contents were not read";
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!level.isLoaded(other))
                return "The other half of this chest is not loaded; contents were not read";
            if (level.getBlockEntity(other) instanceof RandomizableContainerBlockEntity loot
                    && loot.getLootTable() != null)
                return "The other half contains unopened loot; contents were not read";
        }
        return null;
    }

    private static String describe(Throwable failure) {
        return shortText(
                failure.getMessage() == null
                        ? failure.getClass().getSimpleName()
                        : failure.getMessage());
    }

    private static String shortText(String value) {
        return value.length() <= 512 ? value : value.substring(0, 509) + "...";
    }
}
