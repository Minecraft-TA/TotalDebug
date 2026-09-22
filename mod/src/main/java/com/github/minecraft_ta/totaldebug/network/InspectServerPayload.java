package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.Objects;

/**
 * Asks the logical server to inspect one subject. The server validates the subject text itself; the answer arrives as
 * a {@link ForwardedInspectionResult} with the same transport id.
 */
public record InspectServerPayload(int transportId, String subject, int flags) implements CustomPacketPayload {
    public static final Type<InspectServerPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(TotalDebug.MOD_ID, "inspect_v1")
    );
    public static final StreamCodec<FriendlyByteBuf, InspectServerPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public InspectServerPayload decode(FriendlyByteBuf buffer) {
            return new InspectServerPayload(buffer.readInt(), buffer.readUtf(SubjectRef.MAX_TEXT_LENGTH), buffer.readInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, InspectServerPayload payload) {
            buffer.writeInt(payload.transportId);
            buffer.writeUtf(payload.subject, SubjectRef.MAX_TEXT_LENGTH);
            buffer.writeInt(payload.flags);
        }
    };

    public InspectServerPayload {
        Objects.requireNonNull(subject, "subject");
    }

    @Override
    public Type<InspectServerPayload> type() {
        return TYPE;
    }
}
