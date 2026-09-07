package behaviorfixtures;

import com.github.minecraft_ta.totaldebug.behavior.DebugBlockBehavior;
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

public class BlockProbe extends DebugBlockBehavior {
    @Override
    public InteractionResult useWithoutItem(BlockState block, Level level, BlockPos pos, Player player,
                                           BlockHitResult hit, CompoundTag state) {
        state.putInt("uses", state.getInt("uses") + 1);
        return InteractionResult.CONSUME;
    }

    @Override
    public ItemInteractionResult useItemOn(ItemStack stack, BlockState block, Level level, BlockPos pos,
                                         Player player, InteractionHand hand, BlockHitResult hit, CompoundTag state) {
        state.putInt("useItemOn", state.getInt("useItemOn") + 1);
        return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
    }
}
