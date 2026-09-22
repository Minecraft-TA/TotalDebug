package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.InspectBlockPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;

/** Server-thread admission. At most one capture per 50 ms across all players. */
public final class ServerBlockInspection {
    private long previousCaptureNanos = System.nanoTime() - 50_000_000L;

    public void inspect(ServerPlayer player, InspectionRequest request) {
        var server = player.getServer();
        if (server == null) return;
        InspectionResult result;
        long now = System.nanoTime();
        if (!player.hasPermissions(2) && !server.isSingleplayerOwner(player.getGameProfile())) {
            result =
                    InspectionResult.failed(
                            request.id(), "Server inspection requires operator permission");
        } else if (now - previousCaptureNanos < 50_000_000L) {
            result =
                    InspectionResult.failed(
                            request.id(), "Inspection is busy; refresh again shortly");
        } else {
            // A paused integrated server still processes requests, but its tick count stops.
            previousCaptureNanos = now;
            result = BlockInspectionCapture.capture(player.level(), request, true, "");
        }
        byte[] bytes;
        try {
            bytes = InspectionCodec.encode(result).getBytes(StandardCharsets.UTF_8);
        } catch (RuntimeException failure) {
            bytes =
                    InspectionCodec.encode(
                                    InspectionResult.failed(
                                            request.id(), "Inspection exceeded the capture limit"))
                            .getBytes(StandardCharsets.UTF_8);
        }
        PacketDistributor.sendToPlayer(
                player, new ForwardedCompanionPayload(InspectBlockPayload.RESULT, bytes));
    }
}
