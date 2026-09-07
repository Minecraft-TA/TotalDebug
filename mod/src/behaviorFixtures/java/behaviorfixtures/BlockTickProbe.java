package behaviorfixtures;

import com.github.minecraft_ta.totaldebug.behavior.DebugBlockBehavior;
import com.github.minecraft_ta.totaldebug.behavior.DebugBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class BlockTickProbe extends DebugBlockBehavior {
    @Override
    public void tick(Level level, BlockPos pos, BlockState block, DebugBlockEntity entity, CompoundTag state) {
        state.putInt("ticks", state.getInt("ticks") + 1);
    }
}
