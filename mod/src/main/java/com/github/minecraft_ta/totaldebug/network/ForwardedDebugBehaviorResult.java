package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import net.minecraft.resources.ResourceLocation;

public final class ForwardedDebugBehaviorResult {
    public static final ResourceLocation MESSAGE_ID = ResourceLocation.fromNamespaceAndPath(
            TotalDebug.MOD_ID, "debug_behavior_result_v1");

    private ForwardedDebugBehaviorResult() { }

    public static ForwardedCompanionPayload encode(DebugBehaviorResult result) {
        return new ForwardedCompanionPayload(MESSAGE_ID, DebugBehaviorCodec.encodeResult(result));
    }

    public static DebugBehaviorResult decode(ForwardedCompanionPayload payload) {
        if (!MESSAGE_ID.equals(payload.messageId())) {
            throw new IllegalArgumentException("Not a forwarded behavior result");
        }
        return DebugBehaviorCodec.decodeResult(payload.body());
    }
}
