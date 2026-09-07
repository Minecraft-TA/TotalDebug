package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.util.Objects;

public final class DebugBehaviorRequestMessage extends AbstractMessage {
    private DebugBehaviorRequest request;

    public DebugBehaviorRequestMessage() { }

    public DebugBehaviorRequestMessage(DebugBehaviorRequest request) {
        this.request = Objects.requireNonNull(request, "request");
    }

    public DebugBehaviorRequest request() { return this.request; }

    @Override public void read(ByteBufferInputStream input) {
        int length = input.readInt();
        if (length < 1 || length > DebugBehaviorCodec.MAX_REQUEST_BYTES) {
            throw new IllegalArgumentException("Behavior request exceeds its wire size limit");
        }
        this.request = DebugBehaviorCodec.decodeRequest(input.readByteArray(length));
    }

    @Override public void write(ByteBufferOutputStream output) {
        byte[] bytes = DebugBehaviorCodec.encodeRequest(this.request);
        output.writeInt(bytes.length);
        output.writeByteArray(bytes);
    }
}
