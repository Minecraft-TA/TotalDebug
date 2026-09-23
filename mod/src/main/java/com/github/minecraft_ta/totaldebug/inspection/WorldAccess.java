package com.github.minecraft_ta.totaldebug.inspection;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import java.util.UUID;

/** The world as seen by one side on behalf of the requesting player. */
public interface WorldAccess {
    /** The loaded level for a dimension, or null when this side has none. */
    Level level(ResourceKey<Level> dimension);

    /** The player who asked for the inspection. */
    Player player();

    /** The level the request comes from, used for subjects without a location such as item types. */
    Level contextLevel();

    /** A loaded entity, or null. */
    Entity entity(UUID uuid);

    RecipeManager recipes();

    RegistryAccess registries();

    /** Whether class links may construct unplaced entities, as spawn-egg links require. */
    boolean constructEntities();
}
