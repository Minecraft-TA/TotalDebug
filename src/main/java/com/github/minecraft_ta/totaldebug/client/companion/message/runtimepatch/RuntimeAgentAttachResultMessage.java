package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageIncoming;
import com.github.tth05.scnet.util.ByteBufferInputStream;

public final class RuntimeAgentAttachResultMessage extends AbstractMessageIncoming {
    private long sessionEpoch;
    private boolean success;
    private String sha256;
    private String detail;

    @Override
    public void read(ByteBufferInputStream messageStream) {
        this.sessionEpoch = messageStream.readLong();
        this.success = messageStream.readBoolean();
        this.sha256 = messageStream.readString();
        this.detail = messageStream.readString();
    }

    public long sessionEpoch() {
        return this.sessionEpoch;
    }

    public boolean success() {
        return this.success;
    }

    public String sha256() {
        return this.sha256;
    }

    public String detail() {
        return this.detail;
    }
}
