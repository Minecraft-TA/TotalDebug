package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.message.InspectTargetPayload;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.util.Objects;

/** Sent by the mod when the player asks to inspect something. */
public final class InspectTargetMessage extends AbstractMessage {
    private InspectTargetPayload payload;

    public InspectTargetMessage() {
    }

    public InspectTargetMessage(SubjectRef subject, String focus) {
        this.payload = new InspectTargetPayload(
                Objects.requireNonNull(subject, "subject").format(),
                Objects.requireNonNullElse(focus, ""));
    }

    @Override
    public void read(ByteBufferInputStream input) {
        this.payload = InspectTargetPayload.read(input);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        this.payload.write(output);
    }

    /** The parsed subject; throws {@link IllegalArgumentException} for a malformed reference. */
    public SubjectRef subject() {
        return SubjectRef.parse(this.payload.subject());
    }

    public String focus() {
        return this.payload.focus();
    }
}
