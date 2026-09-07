package com.github.minecraft_ta.totaldebug.behavior;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Override the desired native hooks. One instance serves every item linked to the definition. */
public abstract non-sealed class DebugItemBehavior extends DebugBehavior {
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand, CompoundTag state) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    public InteractionResult useOn(UseOnContext context, CompoundTag state) {
        return InteractionResult.PASS;
    }

    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected, CompoundTag state) {
    }
}
