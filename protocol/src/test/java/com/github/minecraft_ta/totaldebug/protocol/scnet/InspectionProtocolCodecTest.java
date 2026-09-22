package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.GoldenMessages;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.tth05.scnet.message.AbstractMessage;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import com.google.gson.JsonParseException;
import java.nio.ByteBuffer;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectionProtocolCodecTest {
    private static final HexFormat HEX = HexFormat.of();
    private static final SubjectRef STONE = new SubjectRef.ItemType("minecraft:stone");

    @Test
    void inspectTargetMatchesTheSharedGoldenBytes() {
        assertArrayEquals(HEX.parseHex(GoldenMessages.INSPECT_TARGET), written(new InspectTargetMessage(STONE, "west")));

        InspectTargetMessage read = read(new InspectTargetMessage(), GoldenMessages.INSPECT_TARGET);

        assertEquals(STONE, read.subject());
        assertEquals("west", read.focus());
    }

    @Test
    void inspectRequestMatchesTheSharedGoldenBytes() {
        assertArrayEquals(HEX.parseHex(GoldenMessages.INSPECT_REQUEST),
                written(new InspectRequestMessage(7, STONE, InspectRequestMessage.INCLUDE_RAW)));

        InspectRequestMessage read = read(new InspectRequestMessage(), GoldenMessages.INSPECT_REQUEST);

        assertEquals(7, read.requestId());
        assertEquals(STONE, read.subject());
        assertTrue(read.hasFlag(InspectRequestMessage.INCLUDE_RAW));
        assertEquals(false, read.hasFlag(InspectRequestMessage.CLIENT_ONLY));
    }

    @Test
    void inspectionResultMatchesTheSharedGoldenBytes() {
        InspectionResult busy = InspectionResult.of(InspectionResult.Status.BUSY, "Too many inspections are pending");

        assertArrayEquals(HEX.parseHex(GoldenMessages.INSPECTION_RESULT), written(new InspectionResultMessage(7, busy)));

        InspectionResultMessage read = read(new InspectionResultMessage(), GoldenMessages.INSPECTION_RESULT);

        assertEquals(7, read.requestId());
        assertEquals(busy, read.result());
    }

    @Test
    void rejectsUnknownRequestFlags() {
        assertThrows(IllegalArgumentException.class, () -> new InspectRequestMessage(1, STONE, 4));
    }

    @Test
    void malformedContentFailsWhenRead() {
        InspectionResultMessage invalid = new InspectionResultMessage(3, "{\"status\":\"OK\"}");
        InspectTargetMessage target = read(new InspectTargetMessage(), "0000000561626364650000000000");

        assertThrows(JsonParseException.class, invalid::result);
        assertThrows(IllegalArgumentException.class, target::subject);
    }

    private static byte[] written(AbstractMessage message) {
        ByteBufferOutputStream output = new ByteBufferOutputStream();
        message.write(output);
        ByteBuffer buffer = output.getBuffer().duplicate();
        buffer.flip();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }

    private static <T extends AbstractMessage> T read(T message, String hex) {
        message.read(new ByteBufferInputStream(ByteBuffer.wrap(HEX.parseHex(hex))));
        return message;
    }
}
