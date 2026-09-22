package com.github.minecraft_ta.totaldebug.protocol.message;

import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

/** Protocol-17 payload. Field order and encoding are shared by both endpoints. */
public record InspectRequestPayload(int requestId, String subject, int flags) {
    public static InspectRequestPayload read(ByteBufferInputStream input) {
        return new InspectRequestPayload(input.readInt(), input.readString(), input.readInt());
    }

    public void write(ByteBufferOutputStream output) {
        output.writeInt(this.requestId);
        output.writeString(this.subject);
        output.writeInt(this.flags);
    }
}
