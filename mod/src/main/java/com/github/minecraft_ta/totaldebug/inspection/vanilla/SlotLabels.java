package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Names for internal inventory slots whose purpose vanilla defines. */
final class SlotLabels {
    private SlotLabels() {
    }

    static String label(BlockEntity blockEntity, int slot) {
        if (blockEntity instanceof AbstractFurnaceBlockEntity) {
            return switch (slot) {
                case 0 -> "#0 Input";
                case 1 -> "#1 Fuel";
                case 2 -> "#2 Output";
                default -> "#" + slot;
            };
        }
        return "#" + slot;
    }
}
