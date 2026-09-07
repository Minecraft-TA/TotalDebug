package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.server.script.ServerDebugBehaviorService;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class TotalDebugNetwork {
    public static final String PROTOCOL_VERSION = "3";

    private final ForwardedCompanionPayloadSink forwardedCompanionPayloads = new ForwardedCompanionPayloadSink();
    private final DebugBehaviorRequestAssembler behaviorRequests = new DebugBehaviorRequestAssembler();

    public TotalDebugNetwork(IEventBus modEventBus) {
        Objects.requireNonNull(modEventBus, "modEventBus").addListener(this::registerPayloads);
    }

    public AutoCloseable installForwardedCompanionReceiver(Consumer<ForwardedCompanionPayload> receiver) {
        return this.forwardedCompanionPayloads.install(receiver);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION).optional();
        registrar.playToServer(DebugBehaviorRequestPayload.TYPE, DebugBehaviorRequestPayload.STREAM_CODEC,
                (payload, context) -> handleBehaviorRequest((ServerPlayer) context.player(), payload));
        registrar.playToClient(
                ForwardedCompanionPayload.TYPE,
                ForwardedCompanionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (!this.forwardedCompanionPayloads.deliver(payload)) {
                        TotalDebug.LOGGER.warn(
                                "Discarding forwarded companion message {} because the companion receiver is not active",
                                payload.messageId()
                        );
                    }
                }
        );
        registrar.playToServer(
                RunServerScriptPayload.TYPE,
                RunServerScriptPayload.STREAM_CODEC,
                (payload, context) -> TotalDebug.get().serverScripts().runScript(
                        (ServerPlayer) context.player(),
                        payload
                )
        );
        registrar.playToServer(
                StopServerScriptPayload.TYPE,
                StopServerScriptPayload.STREAM_CODEC,
                (payload, context) -> TotalDebug.get().serverScripts().stopScript(
                        (ServerPlayer) context.player(),
                        payload.scriptId()
                )
        );
    }

    private void handleBehaviorRequest(ServerPlayer player, DebugBehaviorRequestPayload payload) {
        String rejection = ServerDebugBehaviorService.rejectionReason(player);
        if (!rejection.isEmpty()) {
            this.behaviorRequests.clear(player.getUUID());
            sendBehaviorResult(player, new DebugBehaviorResult(payload.requestId(), false, rejection, "", null));
            return;
        }
        try {
            this.behaviorRequests.accept(player.getUUID(), payload).ifPresent(request ->
                    sendBehaviorResult(player, TotalDebug.get().serverBehaviors().handle(player, request)));
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.warn("Unable to process behavior request {}", payload.requestId(), exception);
            String detail = exception.getMessage();
            sendBehaviorResult(player, new DebugBehaviorResult(payload.requestId(), false,
                    "Behavior request failed: " + (detail == null ? exception.getClass().getSimpleName()
                            : detail.substring(0, Math.min(detail.length(), 8000))), "", null));
        }
    }

    private static void sendBehaviorResult(ServerPlayer player, DebugBehaviorResult result) {
        if (player.connection.hasChannel(ForwardedCompanionPayload.TYPE)) {
            player.connection.send(ForwardedDebugBehaviorResult.encode(result));
        }
    }

    public void clearBehaviorRequests(UUID playerId) { this.behaviorRequests.clear(playerId); }

    public void clearBehaviorRequests() { this.behaviorRequests.clear(); }

    public void expireBehaviorRequests(MinecraftServer server) {
        for (DebugBehaviorRequestAssembler.Expired expired : this.behaviorRequests.expire()) {
            ServerPlayer player = server.getPlayerList().getPlayer(expired.playerId());
            if (player != null) sendBehaviorResult(player, new DebugBehaviorResult(expired.requestId(), false,
                    "Behavior request transfer timed out", "", null));
        }
    }
}
