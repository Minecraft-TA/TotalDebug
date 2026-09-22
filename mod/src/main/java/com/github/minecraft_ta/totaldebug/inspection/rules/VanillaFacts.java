package com.github.minecraft_ta.totaldebug.inspection.rules;

import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactPaths;

/** Aspect ids and fact keys shared by providers and the diagnoses that cite their facts. */
public final class VanillaFacts {
    public static final String BLOCK = "total_debug:block";
    public static final String LOOT = "total_debug:loot";
    public static final String INVENTORY = "total_debug:inventory";
    public static final String AUTOMATION = "total_debug:automation";
    public static final String CONNECTIONS = "total_debug:connections";
    public static final String FACE = "total_debug:face";
    public static final String FURNACE = "minecraft:furnace";
    public static final String HOPPER = "minecraft:hopper";
    public static final String DISPENSER = "minecraft:dispenser";
    public static final String STACK = "total_debug:stack";
    public static final String COMPONENTS = "total_debug:components";
    public static final String ITEM_CONTENTS = "total_debug:item_contents";
    public static final String ITEM_FLUIDS = "total_debug:item_fluids";
    public static final String ITEM_ENERGY = "total_debug:item_energy";
    public static final String ITEM_TYPE = "total_debug:item_type";
    public static final String RECIPE = "total_debug:recipe";
    public static final String ENTITY = "total_debug:entity";

    public static final String TICKING = "ticking";
    public static final String REDSTONE = "redstone";
    public static final String PROGRESS = "progress";
    public static final String BURN = "burn";
    public static final String FUEL_VALUE = "fuel_value";
    public static final String RECIPE_FACT = "recipe";
    public static final String OUTPUT_ACCEPTANCE = "output";
    public static final String ENABLED = "enabled";
    public static final String COOLDOWN = "cooldown";
    public static final String PUSH = "push";
    public static final String PULL = "pull";

    public static final String FURNACE_CLASS = "net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity";
    public static final String HOPPER_CLASS = "net.minecraft.world.level.block.entity.HopperBlockEntity";
    public static final String HOOKS_CLASS = "net.neoforged.neoforge.items.VanillaInventoryCodeHooks";

    public static final CodeRef FURNACE_MERGE_RULE = CodeRef.ofMethod(FURNACE_CLASS,
            "canBurn(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/item/crafting/RecipeHolder;"
                    + "Lnet/minecraft/core/NonNullList;ILnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;)Z");
    public static final CodeRef FURNACE_SLOT_RULE = CodeRef.ofMethod(FURNACE_CLASS,
            "canPlaceItem(ILnet/minecraft/world/item/ItemStack;)Z");
    public static final CodeRef HOPPER_PUSH_RULE = CodeRef.ofMethod(HOOKS_CLASS,
            "insertHook(Lnet/minecraft/world/level/block/entity/HopperBlockEntity;)Z");
    public static final CodeRef HOPPER_PULL_RULE = CodeRef.ofMethod(HOOKS_CLASS,
            "extractHook(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/entity/Hopper;)Ljava/lang/Boolean;");
    public static final CodeRef HOPPER_TICK_RULE = CodeRef.ofMethod(HOPPER_CLASS,
            "tryMoveItems(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;Ljava/util/function/BooleanSupplier;)Z");

    public static final String SIMULATED = "Simulated with the item capability; nothing was moved";

    private VanillaFacts() {
    }

    public static String slotKey(int slot) {
        return "slot." + slot;
    }

    public static String path(String aspect, String... keys) {
        return FactPaths.of(aspect, keys);
    }
}
