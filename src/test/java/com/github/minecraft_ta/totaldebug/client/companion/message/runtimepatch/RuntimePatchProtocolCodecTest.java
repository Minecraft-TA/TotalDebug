package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimePatchProtocolCodecTest {
    private static final HexFormat HEX = HexFormat.of();
    private static final byte[] COMMAND_GOLDEN = HEX.parseHex(
            "020000000172000000000000000163000000016800000000000000020102"
    );
    private static final byte[] RESULT_GOLDEN = HEX.parseHex(
            "00000001720201000000026f6b00000001630000000142000000014c00000000"
                    + "0000000153000000016e000000016f0000000174000000020102"
    );

    @Test
    void commandReadsTheSharedGoldenBytes() {
        RuntimePatchCommandMessage message = new RuntimePatchCommandMessage();

        message.read(new ByteBufferInputStream(ByteBuffer.wrap(COMMAND_GOLDEN)));

        assertEquals(RuntimePatchCommandMessage.APPLY, message.operation());
        assertEquals("r", message.requestId());
        assertEquals("", message.binaryName());
        assertEquals("c", message.classId());
        assertEquals("h", message.expectedHash());
        assertEquals("", message.transactionId());
        assertArrayEquals(new byte[]{1, 2}, message.replacementBytes());
    }

    @Test
    void resultMatchesTheSharedGoldenBytes() {
        RuntimePatchResultMessage message = new RuntimePatchResultMessage(
                "r",
                RuntimePatchCommandMessage.APPLY,
                true,
                "ok",
                "c",
                "B",
                "L",
                "",
                "S",
                "n",
                "o",
                "t",
                new byte[]{1, 2}
        );
        ByteBufferOutputStream output = new ByteBufferOutputStream();

        message.write(output);

        assertArrayEquals(RESULT_GOLDEN, writtenBytes(output));
    }

    private static byte[] writtenBytes(ByteBufferOutputStream output) {
        ByteBuffer buffer = output.getBuffer().duplicate();
        buffer.flip();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }
}
