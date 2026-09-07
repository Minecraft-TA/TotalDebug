package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;

public final class BehaviorTemplates {
    private BehaviorTemplates() { }

    public static String source(String className, Kind kind) {
        return switch (kind) {
            case ITEM -> """
                    import com.github.minecraft_ta.totaldebug.behavior.DebugItemBehavior;
                    import net.minecraft.nbt.CompoundTag;
                    import net.minecraft.network.chat.Component;
                    import net.minecraft.world.InteractionHand;
                    import net.minecraft.world.InteractionResultHolder;
                    import net.minecraft.world.entity.player.Player;
                    import net.minecraft.world.item.ItemStack;
                    import net.minecraft.world.level.Level;

                    // Hooks run on the server. Persist per-stack values in state.
                    // Apply installs this source for every object linked to this saved behavior.
                    public class %s extends DebugItemBehavior {
                        @Override
                        public InteractionResultHolder<ItemStack> use(
                                Level level, Player player, InteractionHand hand, CompoundTag state) {
                            int uses = state.getInt("uses") + 1;
                            state.putInt("uses", uses);
                            player.displayClientMessage(Component.literal("Uses: " + uses), true);
                            return InteractionResultHolder.success(player.getItemInHand(hand));
                        }
                    }
                    """.formatted(className);
            case BLOCK -> """
                    import com.github.minecraft_ta.totaldebug.behavior.DebugBlockBehavior;
                    import net.minecraft.core.BlockPos;
                    import net.minecraft.nbt.CompoundTag;
                    import net.minecraft.network.chat.Component;
                    import net.minecraft.world.InteractionResult;
                    import net.minecraft.world.entity.player.Player;
                    import net.minecraft.world.level.Level;
                    import net.minecraft.world.level.block.state.BlockState;
                    import net.minecraft.world.phys.BlockHitResult;

                    // Hooks run on the server. Persist per-block values in state.
                    // Bind held transfers this behavior to the debug block when placed.
                    public class %s extends DebugBlockBehavior {
                        @Override
                        public InteractionResult useWithoutItem(BlockState blockState, Level level,
                                BlockPos pos, Player player, BlockHitResult hit, CompoundTag state) {
                            int uses = state.getInt("uses") + 1;
                            state.putInt("uses", uses);
                            player.displayClientMessage(Component.literal("Uses: " + uses), true);
                            return InteractionResult.SUCCESS;
                        }
                    }
                    """.formatted(className);
        };
    }
}
