package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageOutgoing;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Objects;

public final class RuntimePatchReadyMessage extends AbstractMessageOutgoing {
    private final long sessionEpoch;
    private final boolean available;
    private final boolean readSupported;
    private final String agentSha256;
    private final boolean redefineSupported;
    private final boolean retransformSupported;
    private final String detail;

    public RuntimePatchReadyMessage(
            long sessionEpoch,
            boolean available,
            boolean readSupported,
            String agentSha256,
            boolean redefineSupported,
            boolean retransformSupported,
            String detail
    ) {
        if (sessionEpoch < 1) {
            throw new IllegalArgumentException("Runtime patch session epoch must be positive");
        }
        this.sessionEpoch = sessionEpoch;
        this.available = available;
        this.readSupported = readSupported;
        this.agentSha256 = Objects.requireNonNull(agentSha256, "agentSha256");
        this.redefineSupported = redefineSupported;
        this.retransformSupported = retransformSupported;
        this.detail = Objects.requireNonNull(detail, "detail");
    }

    @Override
    public void write(ByteBufferOutputStream messageStream) {
        messageStream.writeLong(this.sessionEpoch);
        messageStream.writeBoolean(this.available);
        messageStream.writeBoolean(this.readSupported);
        messageStream.writeString(this.agentSha256);
        messageStream.writeBoolean(this.redefineSupported);
        messageStream.writeBoolean(this.retransformSupported);
        messageStream.writeString(this.detail);
    }
}
