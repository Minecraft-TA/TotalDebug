package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.Objects;

public final class DebugItem extends Item {
    public DebugItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResultHolder.pass(stack);
        var link = DebugObjectLink.read(stack);
        var behavior = behavior(serverLevel, link);
        if (behavior == null) return InteractionResultHolder.pass(stack);
        try {
            var result = Objects.requireNonNull(behavior.item().use(level, player, hand, link.state()), "use result");
            Objects.requireNonNull(result.getResult(), "use interaction result");
            Objects.requireNonNull(result.getObject(), "use result stack");
            return result;
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(serverLevel).disable(link.definitionId(), failure);
            return InteractionResultHolder.pass(stack);
        } finally {
            link.writeAfterCallback(stack);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.PASS;
        var stack = context.getItemInHand();
        var link = DebugObjectLink.read(stack);
        var behavior = behavior(level, link);
        if (behavior == null) return InteractionResult.PASS;
        try {
            return Objects.requireNonNull(behavior.item().useOn(context, link.state()), "useOn result");
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(level).disable(link.definitionId(), failure);
            return InteractionResult.PASS;
        } finally {
            link.writeAfterCallback(stack);
        }
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        var link = DebugObjectLink.read(stack);
        var behavior = behavior(serverLevel, link);
        if (behavior == null || !behavior.hasItemTick()) return;
        try {
            behavior.item().inventoryTick(stack, level, entity, slot, selected, link.state());
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(serverLevel).disable(link.definitionId(), failure);
        } finally {
            link.writeAfterCallback(stack);
        }
    }

    private static InstalledBehavior behavior(ServerLevel level, DebugObjectLink link) {
        DebugBehaviorSavedData.requireServerThread(level);
        if (link.definitionId() == null) return null;
        var behavior = DebugBehaviorSavedData.get(level).behavior(link.definitionId());
        return behavior != null && behavior.kind() == Kind.ITEM ? behavior : null;
    }
}
