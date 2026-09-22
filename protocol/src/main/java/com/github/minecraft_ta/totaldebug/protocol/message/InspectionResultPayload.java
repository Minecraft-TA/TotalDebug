package com.github.minecraft_ta.totaldebug.protocol.message;

import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

/**
 * Protocol-17 payload. {@code json} is an {@code InspectionCodec} document; the receiver decodes and validates it.
 */
public record InspectionResultPayload(int requestId, String json) {
    public static InspectionResultPayload read(ByteBufferInputStream input) {
        return new InspectionResultPayload(input.readInt(), input.readString());
    }

    public void write(ByteBufferOutputStream output) {
        output.writeInt(this.requestId);
        output.writeString(this.json);
    }
}
