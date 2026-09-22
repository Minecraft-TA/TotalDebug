package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Objects;

public final class InspectionResultMessage extends AbstractMessage {
    private InspectionResult value;

    public InspectionResultMessage() {}

    public InspectionResultMessage(InspectionResult value) {
        this.value = Objects.requireNonNull(value);
    }

    public InspectionResult value() {
        return value;
    }

    @Override
    public void read(ByteBufferInputStream input) {
        value = InspectionCodec.decode(input.readString(), InspectionResult.class);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        output.writeString(InspectionCodec.encode(value));
    }
}
