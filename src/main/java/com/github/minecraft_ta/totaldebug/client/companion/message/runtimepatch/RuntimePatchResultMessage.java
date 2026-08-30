package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageOutgoing;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Arrays;
import java.util.Objects;

public final class RuntimePatchResultMessage extends AbstractMessageOutgoing {
    private final String requestId;
    private final byte operation;
    private final boolean success;
    private final String detail;
    private final String classId;
    private final String binaryName;
    private final String classLoader;
    private final String moduleName;
    private final String codeSource;
    private final String currentHash;
    private final String previousHash;
    private final String transactionId;
    private final byte[] classBytes;

    public RuntimePatchResultMessage(
            String requestId,
            byte operation,
            boolean success,
            String detail,
            String classId,
            String binaryName,
            String classLoader,
            String moduleName,
            String codeSource,
            String currentHash,
            String previousHash,
            String transactionId,
            byte[] classBytes
    ) {
        this.requestId = Objects.requireNonNull(requestId, "requestId");
        this.operation = operation;
        this.success = success;
        this.detail = Objects.requireNonNull(detail, "detail");
        this.classId = Objects.requireNonNull(classId, "classId");
        this.binaryName = Objects.requireNonNull(binaryName, "binaryName");
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader");
        this.moduleName = Objects.requireNonNull(moduleName, "moduleName");
        this.codeSource = Objects.requireNonNull(codeSource, "codeSource");
        this.currentHash = Objects.requireNonNull(currentHash, "currentHash");
        this.previousHash = Objects.requireNonNull(previousHash, "previousHash");
        this.transactionId = Objects.requireNonNull(transactionId, "transactionId");
        this.classBytes = Arrays.copyOf(Objects.requireNonNull(classBytes, "classBytes"), classBytes.length);
        if (this.classBytes.length > RuntimePatchCommandMessage.MAX_CLASS_BYTES) {
            throw new IllegalArgumentException("Captured class exceeds maximum size");
        }
    }

    @Override
    public void write(ByteBufferOutputStream messageStream) {
        messageStream.writeString(this.requestId);
        messageStream.writeByte(this.operation);
        messageStream.writeBoolean(this.success);
        messageStream.writeString(this.detail);
        messageStream.writeString(this.classId);
        messageStream.writeString(this.binaryName);
        messageStream.writeString(this.classLoader);
        messageStream.writeString(this.moduleName);
        messageStream.writeString(this.codeSource);
        messageStream.writeString(this.currentHash);
        messageStream.writeString(this.previousHash);
        messageStream.writeString(this.transactionId);
        messageStream.writeInt(this.classBytes.length);
        messageStream.writeByteArray(this.classBytes);
    }
}
