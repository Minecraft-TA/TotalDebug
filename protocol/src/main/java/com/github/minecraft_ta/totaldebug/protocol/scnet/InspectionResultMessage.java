package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.message.InspectionResultPayload;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import java.util.Objects;

/** The answer to an {@link InspectRequestMessage}, correlated by request id. */
public final class InspectionResultMessage extends AbstractMessage {
    private InspectionResultPayload payload;

    public InspectionResultMessage() {
    }

    public InspectionResultMessage(int requestId, InspectionResult result) {
        this(requestId, InspectionCodec.encode(result).json());
    }

    /** Forwards an already encoded document, such as one received from the game server. */
    public InspectionResultMessage(int requestId, String json) {
        this.payload = new InspectionResultPayload(requestId, Objects.requireNonNull(json, "json"));
    }

    @Override
    public void read(ByteBufferInputStream input) {
        this.payload = InspectionResultPayload.read(input);
    }

    @Override
    public void write(ByteBufferOutputStream output) {
        this.payload.write(output);
    }

    public int requestId() {
        return this.payload.requestId();
    }

    /** Decodes and validates the document; throws {@code JsonParseException} for an invalid one. */
    public InspectionResult result() {
        return InspectionCodec.decode(this.payload.json());
    }
}
