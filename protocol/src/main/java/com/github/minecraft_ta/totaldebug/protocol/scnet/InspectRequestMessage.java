package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Objects;

public final class InspectRequestMessage extends AbstractMessage {
    private InspectionRequest value;

    public InspectRequestMessage() {}

    public InspectRequestMessage(InspectionRequest value) {
        this.value = Objects.requireNonNull(value);
    }

    public InspectionRequest value() {
        return value;
    }

    @Override
    public void read(ByteBufferInputStream input) {
        value = InspectionCodec.decode(input.readString(), InspectionRequest.class);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        output.writeString(InspectionCodec.encode(value));
    }
}
