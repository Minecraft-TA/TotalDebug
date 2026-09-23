package com.github.minecraft_ta.totaldebug.server.inspection;

import com.github.minecraft_ta.totaldebug.inspection.WorldAccess;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import java.util.Objects;
import java.util.UUID;

/** The logical server's worlds, read on the server thread on behalf of one player. */
final class ServerWorldAccess implements WorldAccess {
    private final MinecraftServer server;
    private final ServerPlayer player;

    ServerWorldAccess(MinecraftServer server, ServerPlayer player) {
        this.server = Objects.requireNonNull(server, "server");
        this.player = Objects.requireNonNull(player, "player");
    }

    @Override
    public Level level(ResourceKey<Level> dimension) {
        return this.server.getLevel(dimension);
    }

    @Override
    public Player player() {
        return this.player;
    }

    @Override
    public Level contextLevel() {
        return this.player.level();
    }

    @Override
    public Entity entity(UUID uuid) {
        for (ServerLevel level : this.server.getAllLevels()) {
            Entity entity = level.getEntity(uuid);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    @Override
    public RecipeManager recipes() {
        return this.server.getRecipeManager();
    }

    @Override
    public RegistryAccess registries() {
        return this.server.registryAccess();
    }

    @Override
    public boolean constructEntities() {
        return false;
    }
}
