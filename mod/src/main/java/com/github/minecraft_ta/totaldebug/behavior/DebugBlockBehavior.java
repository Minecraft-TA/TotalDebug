package com.github.minecraft_ta.totaldebug.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Override the desired native hooks. State is separate for each placed block entity. */
public abstract non-sealed class DebugBlockBehavior extends DebugBehavior {
    public InteractionResult useWithoutItem(BlockState blockState, Level level, BlockPos pos, Player player,
                                           BlockHitResult hit, CompoundTag state) {
        return InteractionResult.PASS;
    }

    public ItemInteractionResult useItemOn(ItemStack stack, BlockState blockState, Level level, BlockPos pos,
                                         Player player, InteractionHand hand, BlockHitResult hit, CompoundTag state) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    public void tick(Level level, BlockPos pos, BlockState blockState, DebugBlockEntity blockEntity, CompoundTag state) {
    }
}
