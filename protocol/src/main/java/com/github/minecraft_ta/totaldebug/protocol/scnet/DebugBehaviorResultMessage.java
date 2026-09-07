package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.util.Objects;

public final class DebugBehaviorResultMessage extends AbstractMessage {
    private DebugBehaviorResult result;

    public DebugBehaviorResultMessage() { }

    public DebugBehaviorResultMessage(DebugBehaviorResult result) {
        this.result = Objects.requireNonNull(result, "result");
    }

    public DebugBehaviorResult result() { return this.result; }

    @Override public void read(ByteBufferInputStream input) {
        int length = input.readInt();
        if (length < 1 || length > DebugBehaviorCodec.MAX_RESULT_BYTES) {
            throw new IllegalArgumentException("Behavior result exceeds its wire size limit");
        }
        this.result = DebugBehaviorCodec.decodeResult(input.readByteArray(length));
    }

    @Override public void write(ByteBufferOutputStream output) {
        byte[] bytes = DebugBehaviorCodec.encodeResult(this.result);
        output.writeInt(bytes.length);
        output.writeByteArray(bytes);
    }
}
