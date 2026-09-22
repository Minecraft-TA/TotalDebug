package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.List;

/** The runtime classes that implement a subject, most specific first. */
public final class ClassLinks {
    private ClassLinks() {
    }

    public static Link code(String label, Class<?> type) {
        return Link.code(label, CodeRef.ofClass(type.getName()));
    }

    public static List<Link> block(BlockState state, BlockEntity blockEntity) {
        List<Link> links = new ArrayList<>(2);
        if (blockEntity != null) {
            links.add(code("Block entity", blockEntity.getClass()));
        }
        links.add(code("Block", state.getBlock().getClass()));
        return List.copyOf(links);
    }

    public static List<Link> entity(Entity entity) {
        return List.of(code("Entity", entity.getClass()));
    }

    /**
     * Classes for an item. A block item also links its block and, when it has one, the block entity class. A spawn
     * egg links the class of the entity it creates only when {@code constructEntities} is set, because that requires
     * constructing an unplaced entity.
     */
    public static List<Link> item(ItemStack stack, Level level, boolean constructEntities) {
        Item item = stack.getItem();
        List<Link> links = new ArrayList<>(3);
        if (constructEntities && level != null && item instanceof SpawnEggItem spawnEgg) {
            Entity entity = spawnEgg.getType(stack).create(level);
            if (entity != null) {
                links.add(code("Spawned entity", entity.getClass()));
            }
        }
        if (item instanceof BlockItem blockItem) {
            Block block = blockItem.getBlock();
            if (block instanceof EntityBlock entityBlock) {
                BlockEntity blockEntity = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
                if (blockEntity != null) {
                    links.add(code("Block entity", blockEntity.getClass()));
                }
            }
            links.add(code("Block", block.getClass()));
        }
        links.add(code("Item", item.getClass()));
        return List.copyOf(links);
    }
}
