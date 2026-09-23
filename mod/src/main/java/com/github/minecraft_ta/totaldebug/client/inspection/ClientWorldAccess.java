package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.inspection.InspectionService;
import com.github.minecraft_ta.totaldebug.inspection.WorldAccess;
import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.InspectServerPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** The client's copy of the world. It only contains what the server has sent. */
final class ClientWorldAccess implements WorldAccess {
    private final Minecraft minecraft;
    private final ClientLevel level;

    private ClientWorldAccess(Minecraft minecraft, ClientLevel level) {
        this.minecraft = minecraft;
        this.level = level;
    }

    @Override
    public Level level(ResourceKey<Level> dimension) {
        return this.level.dimension().equals(dimension) ? this.level : null;
    }

    @Override
    public Player player() {
        return this.minecraft.player;
    }

    @Override
    public Level contextLevel() {
        return this.level;
    }

    @Override
    public Entity entity(UUID uuid) {
        for (Entity entity : this.level.entitiesForRendering()) {
            if (entity.getUUID().equals(uuid)) {
                return entity;
            }
        }
        return null;
    }

    @Override
    public RecipeManager recipes() {
        return this.level.getRecipeManager();
    }

    @Override
    public RegistryAccess registries() {
        return this.level.registryAccess();
    }

    @Override
    public boolean constructEntities() {
        return true;
    }

    /** Builds a client copy on the client thread. */
    static InspectionResult inspectLocally(InspectionService service, SubjectRef subject, boolean includeRaw) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return InspectionResult.of(InspectionResult.Status.UNAVAILABLE, "Join a world to inspect it.");
        }
        return service.inspect(subject, new ClientWorldAccess(minecraft, minecraft.level),
                new InspectionService.Options(Capture.Side.CLIENT, Capture.Authority.CLIENT_COPY, includeRaw, false));
    }

    /** The NeoForge channel to the logical server, available when the server runs a matching TotalDebug. */
    static final class NeoForgeTransport implements ClientInspectionService.ServerTransport {
        @Override
        public boolean available() {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            return connection != null && connection.hasChannel(InspectServerPayload.TYPE)
                    && connection.hasChannel(ForwardedCompanionPayload.TYPE);
        }

        @Override
        public void send(InspectServerPayload payload) {
            PacketDistributor.sendToServer(payload);
        }
    }
}
