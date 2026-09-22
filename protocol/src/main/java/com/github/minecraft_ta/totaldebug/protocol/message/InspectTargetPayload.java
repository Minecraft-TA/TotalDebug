package com.github.minecraft_ta.totaldebug.protocol.message;

import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

/**
 * Protocol-17 payload. Asks Companion to open an inspection of {@code subject}. {@code focus} names the part the
 * player pointed at, such as the block side that was hit, or is empty.
 */
public record InspectTargetPayload(String subject, String focus) {
    public static InspectTargetPayload read(ByteBufferInputStream input) {
        return new InspectTargetPayload(input.readString(), input.readString());
    }

    public void write(ByteBufferOutputStream output) {
        output.writeString(this.subject);
        output.writeString(this.focus);
    }
}
