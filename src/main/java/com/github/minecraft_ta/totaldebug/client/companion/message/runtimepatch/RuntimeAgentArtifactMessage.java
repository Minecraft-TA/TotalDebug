package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.message.AbstractMessageOutgoing;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Arrays;
import java.util.Objects;

public final class RuntimeAgentArtifactMessage extends AbstractMessageOutgoing {
    public static final int MAX_AGENT_BYTES = 1_048_576;

    private final int protocolVersion;
    private final long sessionEpoch;
    private final long processId;
    private final String sha256;
    private final byte[] agentJar;
    private final boolean installed;

    public RuntimeAgentArtifactMessage(
            int protocolVersion,
            long sessionEpoch,
            long processId,
            String sha256,
            byte[] agentJar,
            boolean installed
    ) {
        if (protocolVersion < 1) {
            throw new IllegalArgumentException("Agent protocol version must be positive");
        }
        if (sessionEpoch < 1) {
            throw new IllegalArgumentException("Runtime patch session epoch must be positive");
        }
        if (processId < 1) {
            throw new IllegalArgumentException("Runtime patch process id must be positive");
        }
        if (!Objects.requireNonNull(sha256, "sha256").matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Agent SHA-256 must be 64 lowercase hexadecimal characters");
        }
        Objects.requireNonNull(agentJar, "agentJar");
        if (agentJar.length == 0 || agentJar.length > MAX_AGENT_BYTES) {
            throw new IllegalArgumentException("Agent JAR size must be between 1 and " + MAX_AGENT_BYTES);
        }
        this.protocolVersion = protocolVersion;
        this.sessionEpoch = sessionEpoch;
        this.processId = processId;
        this.sha256 = sha256;
        this.agentJar = Arrays.copyOf(agentJar, agentJar.length);
        this.installed = installed;
    }

    @Override
    public void write(ByteBufferOutputStream messageStream) {
        messageStream.writeInt(this.protocolVersion);
        messageStream.writeLong(this.sessionEpoch);
        messageStream.writeLong(this.processId);
        messageStream.writeString(this.sha256);
        messageStream.writeInt(this.agentJar.length);
        messageStream.writeByteArray(this.agentJar);
        messageStream.writeBoolean(this.installed);
    }
}
