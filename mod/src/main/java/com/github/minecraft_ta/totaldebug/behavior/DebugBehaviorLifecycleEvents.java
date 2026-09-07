package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = TotalDebug.MOD_ID)
final class DebugBehaviorLifecycleEvents {
    private DebugBehaviorLifecycleEvents() { }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        try {
            DebugBehaviorSavedData.get(event.getServer().overworld());
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.error("Unable to restore world debug behaviors: {}", exception.getMessage(), exception);
        }
    }

    @SubscribeEvent
    static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TotalDebug.get().network().clearBehaviorRequests(player.getUUID());
        }
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        TotalDebug.get().network().expireBehaviorRequests(event.getServer());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        TotalDebug.get().network().clearBehaviorRequests();
    }
}
