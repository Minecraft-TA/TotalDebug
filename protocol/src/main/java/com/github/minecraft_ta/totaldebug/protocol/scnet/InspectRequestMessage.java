package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.message.InspectRequestPayload;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.util.Objects;

/** Sent by Companion to request one inspection; answered by an {@link InspectionResultMessage}. */
public final class InspectRequestMessage extends AbstractMessage {
    /** Also capture the raw Java fields of the inspected object. */
    public static final int INCLUDE_RAW = 1;
    /** Build from the client's copy of the world without asking the server. */
    public static final int CLIENT_ONLY = 2;
    public static final int KNOWN_FLAGS = INCLUDE_RAW | CLIENT_ONLY;

    private InspectRequestPayload payload;

    public InspectRequestMessage() {
    }

    public InspectRequestMessage(int requestId, SubjectRef subject, int flags) {
        if ((flags & ~KNOWN_FLAGS) != 0) {
            throw new IllegalArgumentException("Unknown inspection flags: " + flags);
        }
        this.payload = new InspectRequestPayload(requestId, Objects.requireNonNull(subject, "subject").format(), flags);
    }

    @Override
    public void read(ByteBufferInputStream input) {
        this.payload = InspectRequestPayload.read(input);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        this.payload.write(output);
    }

    public int requestId() {
        return this.payload.requestId();
    }

    /** The parsed subject; throws {@link IllegalArgumentException} for a malformed reference. */
    public SubjectRef subject() {
        return SubjectRef.parse(this.payload.subject());
    }

    public int flags() {
        return this.payload.flags();
    }

    public boolean hasFlag(int flag) {
        return (this.payload.flags() & flag) == flag;
    }
}
