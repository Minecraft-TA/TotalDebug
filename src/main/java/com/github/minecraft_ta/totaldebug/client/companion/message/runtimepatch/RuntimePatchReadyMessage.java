package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageOutgoing;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Objects;

public final class RuntimePatchReadyMessage extends AbstractMessageOutgoing {
    private final boolean available;
    private final String agentSha256;
    private final boolean redefineSupported;
    private final boolean retransformSupported;
    private final String detail;

    public RuntimePatchReadyMessage(
            boolean available,
            String agentSha256,
            boolean redefineSupported,
            boolean retransformSupported,
            String detail
    ) {
        this.available = available;
        this.agentSha256 = Objects.requireNonNull(agentSha256, "agentSha256");
        this.redefineSupported = redefineSupported;
        this.retransformSupported = retransformSupported;
        this.detail = Objects.requireNonNull(detail, "detail");
    }

    @Override
    public void write(ByteBufferOutputStream messageStream) {
        messageStream.writeBoolean(this.available);
        messageStream.writeString(this.agentSha256);
        messageStream.writeBoolean(this.redefineSupported);
        messageStream.writeBoolean(this.retransformSupported);
        messageStream.writeString(this.detail);
    }
}
