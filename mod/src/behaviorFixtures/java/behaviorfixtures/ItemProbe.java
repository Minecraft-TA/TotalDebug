package behaviorfixtures;

import com.github.minecraft_ta.totaldebug.behavior.DebugItemBehavior;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class ItemProbe extends DebugItemBehavior {
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand, CompoundTag state) {
        state.putInt("uses", state.getInt("uses") + 1);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public InteractionResult useOn(UseOnContext context, CompoundTag state) {
        state.putInt("useOn", state.getInt("useOn") + 1);
        if (state.getBoolean("throw")) throw new IllegalStateException("fixture callback failure");
        if (state.getBoolean("consume")) context.getItemInHand().shrink(1);
        return InteractionResult.FAIL;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected, CompoundTag state) {
        state.putInt("ticks", state.getInt("ticks") + 1);
        state.putBoolean("selected", selected);
    }
}
