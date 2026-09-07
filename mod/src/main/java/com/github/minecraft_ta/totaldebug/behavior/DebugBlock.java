package com.github.minecraft_ta.totaldebug.behavior;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Objects;

public final class DebugBlock extends BaseEntityBlock {
    public static final MapCodec<DebugBlock> CODEC = simpleCodec(DebugBlock::new);

    public DebugBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DebugBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, DebugObjects.DEBUG_BLOCK_ENTITY.get(), DebugBlockEntity::tick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof DebugBlockEntity blockEntity) {
            blockEntity.setLink(DebugObjectLink.read(stack));
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel serverLevel)
                || !(level.getBlockEntity(pos) instanceof DebugBlockEntity blockEntity)) return InteractionResult.PASS;
        var behavior = blockEntity.behavior(serverLevel);
        if (behavior == null) return InteractionResult.PASS;
        var link = blockEntity.link();
        try {
            return Objects.requireNonNull(behavior.block().useWithoutItem(state, level, pos, player, hit, link.state()),
                    "useWithoutItem result");
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(serverLevel).disable(link.definitionId(), failure);
            return InteractionResult.PASS;
        } finally {
            blockEntity.setChanged();
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level instanceof ServerLevel serverLevel)
                || !(level.getBlockEntity(pos) instanceof DebugBlockEntity blockEntity)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        var behavior = blockEntity.behavior(serverLevel);
        if (behavior == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        var link = blockEntity.link();
        try {
            return Objects.requireNonNull(behavior.block().useItemOn(stack, state, level, pos, player, hand, hit, link.state()),
                    "useItemOn result");
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(serverLevel).disable(link.definitionId(), failure);
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        } finally {
            blockEntity.setChanged();
        }
    }
}
