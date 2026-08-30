package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageIncoming;
import com.github.tth05.scnet.util.ByteBufferInputStream;

public final class RuntimePatchCommandMessage extends AbstractMessageIncoming {
    public static final byte READ_CURRENT = 1;
    public static final byte APPLY = 2;
    public static final byte ROLLBACK = 3;
    public static final int MAX_CLASS_BYTES = 4 * 1024 * 1024;

    private byte operation;
    private String requestId;
    private long sessionEpoch;
    private long deadlineEpochMillis;
    private String binaryName;
    private String classId;
    private long expectedRevision;
    private String expectedHash;
    private String transactionId;
    private byte[] replacementBytes;

    @Override
    public void read(ByteBufferInputStream messageStream) {
        this.operation = messageStream.readByte();
        if (this.operation < READ_CURRENT || this.operation > ROLLBACK) {
            throw new IllegalArgumentException("Unknown runtime patch operation: " + this.operation);
        }
        this.requestId = messageStream.readString();
        this.sessionEpoch = messageStream.readLong();
        this.deadlineEpochMillis = messageStream.readLong();
        this.binaryName = messageStream.readString();
        this.classId = messageStream.readString();
        this.expectedRevision = messageStream.readLong();
        this.expectedHash = messageStream.readString();
        this.transactionId = messageStream.readString();
        int replacementLength = messageStream.readInt();
        if (replacementLength < 0 || replacementLength > MAX_CLASS_BYTES) {
            throw new IllegalArgumentException("Replacement class size is out of range: " + replacementLength);
        }
        this.replacementBytes = messageStream.readByteArray(replacementLength);
    }

    public byte operation() {
        return this.operation;
    }

    public String requestId() {
        return this.requestId;
    }

    public long sessionEpoch() {
        return this.sessionEpoch;
    }

    public long deadlineEpochMillis() {
        return this.deadlineEpochMillis;
    }

    public String binaryName() {
        return this.binaryName;
    }

    public String classId() {
        return this.classId;
    }

    public long expectedRevision() {
        return this.expectedRevision;
    }

    public String expectedHash() {
        return this.expectedHash;
    }

    public String transactionId() {
        return this.transactionId;
    }

    public byte[] replacementBytes() {
        return this.replacementBytes.clone();
    }
}
