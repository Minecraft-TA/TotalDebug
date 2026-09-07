package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A fragment below Minecraft's 32 KiB server-bound payload limit. */
public record DebugBehaviorRequestPayload(UUID requestId, int totalBytes, int chunkIndex, byte[] body)
        implements CustomPacketPayload {
    public static final int CHUNK_BYTES = 24 * 1024;
    public static final Type<DebugBehaviorRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(TotalDebug.MOD_ID, "debug_behavior_request_v1"));
    public static final StreamCodec<FriendlyByteBuf, DebugBehaviorRequestPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public DebugBehaviorRequestPayload decode(FriendlyByteBuf buffer) {
            return new DebugBehaviorRequestPayload(buffer.readUUID(), buffer.readInt(), buffer.readInt(),
                    buffer.readByteArray(CHUNK_BYTES));
        }
        @Override public void encode(FriendlyByteBuf buffer, DebugBehaviorRequestPayload payload) {
            buffer.writeUUID(payload.requestId);
            buffer.writeInt(payload.totalBytes);
            buffer.writeInt(payload.chunkIndex);
            buffer.writeByteArray(payload.body);
        }
    };

    public DebugBehaviorRequestPayload {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(body, "body");
        if (totalBytes < 1 || totalBytes > DebugBehaviorCodec.MAX_REQUEST_BYTES) {
            throw new IllegalArgumentException("Behavior transfer exceeds the 4 MiB limit");
        }
        int count = (totalBytes + CHUNK_BYTES - 1) / CHUNK_BYTES;
        if (chunkIndex < 0 || chunkIndex >= count
                || body.length != Math.min(CHUNK_BYTES, totalBytes - chunkIndex * CHUNK_BYTES)) {
            throw new IllegalArgumentException("Invalid behavior request chunk size or index");
        }
        body = body.clone();
    }

    @Override public byte[] body() { return this.body.clone(); }
    @Override public Type<DebugBehaviorRequestPayload> type() { return TYPE; }

    public static List<DebugBehaviorRequestPayload> fragment(DebugBehaviorRequest request) {
        byte[] bytes = DebugBehaviorCodec.encodeRequest(request);
        List<DebugBehaviorRequestPayload> chunks = new ArrayList<>();
        for (int offset = 0; offset < bytes.length; offset += CHUNK_BYTES) {
            chunks.add(new DebugBehaviorRequestPayload(request.requestId(), bytes.length, offset / CHUNK_BYTES,
                    Arrays.copyOfRange(bytes, offset, Math.min(bytes.length, offset + CHUNK_BYTES))));
        }
        return List.copyOf(chunks);
    }
}
