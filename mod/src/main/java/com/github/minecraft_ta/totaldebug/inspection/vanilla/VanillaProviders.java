package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.AspectProvider;
import java.util.List;

/** The providers that ship with TotalDebug, in display order. */
public final class VanillaProviders {
    private VanillaProviders() {
    }

    public static List<AspectProvider<?>> all() {
        return List.of(
                new MachineProviders.Furnace(),
                new MachineProviders.Hopper(),
                new MachineProviders.Dispenser(),
                new BlockProviders.PendingLoot(),
                new BlockProviders.Inventory(),
                new BlockProviders.Connections(),
                new BlockProviders.Automation(),
                new BlockProviders.Face(),
                new BlockProviders.BlockFacts(),
                new ItemProviders.Stack(),
                new ItemProviders.Components(),
                new ItemProviders.StoredContents(),
                new ItemProviders.ItemType(),
                new DefinitionProviders.RecipeFacts(),
                new DefinitionProviders.EntityFacts()
        );
    }
}
