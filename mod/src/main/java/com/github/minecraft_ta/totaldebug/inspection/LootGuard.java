package com.github.minecraft_ta.totaldebug.inspection;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.loot.LootTable;
import java.util.Optional;

/**
 * Reading a container that still has a loot table generates its loot. Every content read and capability query goes
 * through this guard first, including the other half of a double chest, which shares one item handler.
 */
public final class LootGuard {
    private LootGuard() {
    }

    /** The pending loot table of the block or of its double-chest partner, if any. */
    public static Optional<String> pendingLoot(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return Optional.empty();
        }
        Optional<String> own = ownPendingLoot(level.getBlockEntity(pos));
        if (own.isPresent()) {
            return own;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos partner = pos.relative(ChestBlock.getConnectedDirection(state));
            if (level.isLoaded(partner)) {
                return ownPendingLoot(level.getBlockEntity(partner));
            }
        }
        return Optional.empty();
    }

    /** True when the position's contents must not be read. Unloaded positions are also unreadable. */
    public static boolean blocksReads(Level level, BlockPos pos) {
        return !level.isLoaded(pos) || pendingLoot(level, pos).isPresent();
    }

    private static Optional<String> ownPendingLoot(BlockEntity blockEntity) {
        if (blockEntity instanceof RandomizableContainer container) {
            ResourceKey<LootTable> table = container.getLootTable();
            if (table != null) {
                return Optional.of(table.location().toString());
            }
        }
        return Optional.empty();
    }
}
