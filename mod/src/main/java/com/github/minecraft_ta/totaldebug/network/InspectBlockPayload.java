package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record InspectBlockPayload(InspectionRequest request) implements CustomPacketPayload {
    public static final Type<InspectBlockPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TotalDebug.MOD_ID, "inspect_block"));
    public static final ResourceLocation RESULT =
            ResourceLocation.fromNamespaceAndPath(TotalDebug.MOD_ID, "block_inspection");
    public static final StreamCodec<FriendlyByteBuf, InspectBlockPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public InspectBlockPayload decode(FriendlyByteBuf buffer) {
                    return new InspectBlockPayload(
                            InspectionCodec.decode(buffer.readUtf(2048), InspectionRequest.class));
                }

                @Override
                public void encode(FriendlyByteBuf buffer, InspectBlockPayload payload) {
                    buffer.writeUtf(InspectionCodec.encode(payload.request()), 2048);
                }
            };

    @Override
    public Type<InspectBlockPayload> type() {
        return TYPE;
    }
}
