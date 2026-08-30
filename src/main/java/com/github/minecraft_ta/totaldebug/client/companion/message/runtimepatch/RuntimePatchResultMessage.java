package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassCaptureProvenance;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassDescriptor;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassFailureCode;
import com.github.tth05.scnet.message.AbstractMessageOutgoing;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class RuntimePatchResultMessage extends AbstractMessageOutgoing {
    public static final int MAX_CANDIDATES = 256;

    private final String requestId;
    private final byte operation;
    private final long sessionEpoch;
    private final boolean success;
    private final RuntimeClassFailureCode failureCode;
    private final String detail;
    private final RuntimeClassDescriptor descriptor;
    private final List<RuntimeClassDescriptor> candidates;
    private final long currentRevision;
    private final long previousRevision;
    private final RuntimeClassCaptureProvenance provenance;
    private final String currentHash;
    private final String previousHash;
    private final String transactionId;
    private final byte[] classBytes;

    public RuntimePatchResultMessage(
            String requestId,
            byte operation,
            long sessionEpoch,
            boolean success,
            RuntimeClassFailureCode failureCode,
            String detail,
            RuntimeClassDescriptor descriptor,
            List<RuntimeClassDescriptor> candidates,
            long currentRevision,
            long previousRevision,
            RuntimeClassCaptureProvenance provenance,
            String currentHash,
            String previousHash,
            String transactionId,
            byte[] classBytes
    ) {
        this.requestId = Objects.requireNonNull(requestId, "requestId");
        this.operation = operation;
        this.sessionEpoch = sessionEpoch;
        this.success = success;
        this.failureCode = Objects.requireNonNull(failureCode, "failureCode");
        this.detail = Objects.requireNonNull(detail, "detail");
        this.descriptor = descriptor;
        this.candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
        this.currentRevision = currentRevision;
        this.previousRevision = previousRevision;
        this.provenance = Objects.requireNonNull(provenance, "provenance");
        this.currentHash = Objects.requireNonNull(currentHash, "currentHash");
        this.previousHash = Objects.requireNonNull(previousHash, "previousHash");
        this.transactionId = Objects.requireNonNull(transactionId, "transactionId");
        this.classBytes = Arrays.copyOf(Objects.requireNonNull(classBytes, "classBytes"), classBytes.length);

        if (success != (failureCode == RuntimeClassFailureCode.NONE)) {
            throw new IllegalArgumentException("Successful results require NONE; failures require a failure code");
        }
        if (success && (sessionEpoch < 1
                || descriptor == null
                || currentRevision < 1
                || provenance == RuntimeClassCaptureProvenance.NONE
                || !this.candidates.isEmpty())) {
            throw new IllegalArgumentException("Successful runtime class results require current snapshot metadata");
        }
        if (!success && (descriptor != null
                || currentRevision != 0
                || previousRevision != 0
                || provenance != RuntimeClassCaptureProvenance.NONE
                || this.classBytes.length != 0)) {
            throw new IllegalArgumentException("Failed runtime class results cannot contain snapshot metadata");
        }
        if (this.candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("Too many runtime classloader candidates");
        }
        if (this.classBytes.length > RuntimePatchCommandMessage.MAX_CLASS_BYTES) {
            throw new IllegalArgumentException("Captured class exceeds maximum size");
        }
    }

    @Override
    public void write(ByteBufferOutputStream messageStream) {
        messageStream.writeString(this.requestId);
        messageStream.writeByte(this.operation);
        messageStream.writeLong(this.sessionEpoch);
        messageStream.writeBoolean(this.success);
        messageStream.writeByte(this.failureCode.wireId());
        messageStream.writeString(this.detail);
        messageStream.writeBoolean(this.descriptor != null);
        if (this.descriptor != null) {
            writeDescriptor(messageStream, this.descriptor);
        }
        messageStream.writeInt(this.candidates.size());
        for (RuntimeClassDescriptor candidate : this.candidates) {
            writeDescriptor(messageStream, candidate);
        }
        messageStream.writeLong(this.currentRevision);
        messageStream.writeLong(this.previousRevision);
        messageStream.writeByte(this.provenance.wireId());
        messageStream.writeString(this.currentHash);
        messageStream.writeString(this.previousHash);
        messageStream.writeString(this.transactionId);
        messageStream.writeInt(this.classBytes.length);
        messageStream.writeByteArray(this.classBytes);
    }

    private static void writeDescriptor(ByteBufferOutputStream stream, RuntimeClassDescriptor descriptor) {
        stream.writeString(descriptor.id().value().toString());
        stream.writeString(descriptor.binaryName());
        stream.writeString(descriptor.classLoaderName());
        stream.writeInt(descriptor.classLoaderIdentityHash());
        stream.writeString(Objects.requireNonNullElse(descriptor.moduleName(), ""));
        stream.writeString(Objects.requireNonNullElse(descriptor.codeSource(), ""));
        stream.writeBoolean(descriptor.modifiable());
    }
}
