package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;

import java.util.Objects;

public final class InspectTargetMessage extends AbstractMessage {
    private BlockTarget value;

    public InspectTargetMessage() {}

    public InspectTargetMessage(BlockTarget value) {
        this.value = Objects.requireNonNull(value);
    }

    public BlockTarget value() {
        return value;
    }

    @Override
    public void read(ByteBufferInputStream input) {
        value = InspectionCodec.decode(input.readString(), BlockTarget.class);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        output.writeString(InspectionCodec.encode(value));
    }
}
