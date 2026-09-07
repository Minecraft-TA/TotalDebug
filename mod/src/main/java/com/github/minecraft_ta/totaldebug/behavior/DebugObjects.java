package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DebugObjects {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TotalDebug.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TotalDebug.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TotalDebug.MOD_ID);

    public static final DeferredItem<DebugItem> DEBUG_ITEM = ITEMS.registerItem("debug_item", DebugItem::new);
    public static final DeferredBlock<DebugBlock> DEBUG_BLOCK = BLOCKS.registerBlock("debug_block", DebugBlock::new,
            BlockBehaviour.Properties.of().strength(1.0F));
    public static final DeferredItem<BlockItem> DEBUG_BLOCK_ITEM = ITEMS.register("debug_block",
            () -> new BlockItem(DEBUG_BLOCK.get(), new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DebugBlockEntity>> DEBUG_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("debug_block", () -> BlockEntityType.Builder.of(DebugBlockEntity::new, DEBUG_BLOCK.get()).build(null));

    private DebugObjects() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }
}
