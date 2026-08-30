package com.github.minecraft_ta.totaldebug.client.companion.message.runtimepatch;

import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassCaptureProvenance;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassDescriptor;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassFailureCode;
import com.github.minecraft_ta.totaldebug.runtime.patch.RuntimeClassId;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RuntimePatchProtocolCodecTest {
    private static final HexFormat HEX = HexFormat.of();
    private static final byte[] COMMAND_GOLDEN = HEX.parseHex(
            "020000000172000000000000000500000000000000090000000000000001630000000000000007"
                    + "000000016800000000000000020102"
    );
    private static final byte[] ATTACH_RESULT_GOLDEN = HEX.parseHex(
            "0000000000000005010000000168000000026f6b"
    );
    private static final byte[] AGENT_ARTIFACT_GOLDEN = HEX.parseHex(
            "0000000100000000000000050000000000000009000000403030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303030303000000002010201"
    );
    private static final byte[] READY_GOLDEN = HEX.parseHex(
            "0000000000000005010100000001680101000000026f6b"
    );
    private static final byte[] SUCCESS_GOLDEN = HEX.parseHex(
            "00000001720200000000000000050100000000026f6b010000002430303030303030302d303030302d"
                    + "303030302d303030302d3030303030303030303030310000000142000000014c0102030400000000"
                    + "000000015301000000000000000000000007000000000000000602000000016e000000016f000000"
                    + "0174000000020102"
    );
    private static final byte[] AMBIGUOUS_GOLDEN = HEX.parseHex(
            "0000000172010000000000000005000200000009616d626967756f757300000000010000002430303030303030"
                    + "302d303030302d303030302d303030302d3030303030303030303030310000000142000000014c010203040000"
                    + "0000000000015301000000000000000000000000000000000000000000000000000000000000000000"
    );

    @Test
    void requiredFailureCodesKeepTheirWireIds() {
        assertEquals(1, RuntimeClassFailureCode.NOT_LOADED.wireId());
        assertEquals(2, RuntimeClassFailureCode.AMBIGUOUS_CLASSLOADER.wireId());
        assertEquals(3, RuntimeClassFailureCode.UNMODIFIABLE.wireId());
        assertEquals(4, RuntimeClassFailureCode.AGENT_UNAVAILABLE.wireId());
        assertEquals(5, RuntimeClassFailureCode.STALE_REVISION_OR_HASH.wireId());
        assertEquals(6, RuntimeClassFailureCode.EXTERNAL_MODIFICATION.wireId());
        assertEquals(7, RuntimeClassFailureCode.INTERNAL_FAILURE.wireId());
    }

    @Test
    void commandReadsTheSharedGoldenBytes() {
        RuntimePatchCommandMessage message = new RuntimePatchCommandMessage();

        message.read(new ByteBufferInputStream(ByteBuffer.wrap(COMMAND_GOLDEN)));

        assertEquals(RuntimePatchCommandMessage.APPLY, message.operation());
        assertEquals("r", message.requestId());
        assertEquals(5, message.sessionEpoch());
        assertEquals(9, message.deadlineEpochMillis());
        assertEquals("", message.binaryName());
        assertEquals("c", message.classId());
        assertEquals(7, message.expectedRevision());
        assertEquals("h", message.expectedHash());
        assertEquals("", message.transactionId());
        assertArrayEquals(new byte[]{1, 2}, message.replacementBytes());
    }

    @Test
    void attachResultReadsTheSessionEpochFromSharedGoldenBytes() {
        RuntimeAgentAttachResultMessage message = new RuntimeAgentAttachResultMessage();

        message.read(new ByteBufferInputStream(ByteBuffer.wrap(ATTACH_RESULT_GOLDEN)));

        assertEquals(5, message.sessionEpoch());
        assertEquals(true, message.success());
        assertEquals("h", message.sha256());
        assertEquals("ok", message.detail());
    }

    @Test
    void agentArtifactWritesTheSessionEpoch() {
        RuntimeAgentArtifactMessage message = new RuntimeAgentArtifactMessage(
                1,
                5,
                9,
                "0".repeat(64),
                new byte[]{1, 2},
                true
        );
        ByteBufferOutputStream output = new ByteBufferOutputStream();

        message.write(output);

        assertArrayEquals(AGENT_ARTIFACT_GOLDEN, writtenBytes(output));
    }

    @Test
    void readyResultWritesReadCapabilityAndSessionEpoch() {
        RuntimePatchReadyMessage message = new RuntimePatchReadyMessage(
                5,
                true,
                true,
                "h",
                true,
                true,
                "ok"
        );
        ByteBufferOutputStream output = new ByteBufferOutputStream();

        message.write(output);

        assertArrayEquals(READY_GOLDEN, writtenBytes(output));
    }

    @Test
    void successfulResultMatchesTheSharedGoldenBytes() {
        RuntimePatchResultMessage message = new RuntimePatchResultMessage(
                "r",
                RuntimePatchCommandMessage.APPLY,
                5,
                true,
                RuntimeClassFailureCode.NONE,
                "ok",
                descriptor(),
                List.of(),
                7,
                6,
                RuntimeClassCaptureProvenance.TOTALDEBUG_REDEFINED,
                "n",
                "o",
                "t",
                new byte[]{1, 2}
        );
        ByteBufferOutputStream output = new ByteBufferOutputStream();

        message.write(output);

        assertArrayEquals(SUCCESS_GOLDEN, writtenBytes(output));
    }

    @Test
    void ambiguousResultWritesStructuredClassloaderCandidates() {
        RuntimePatchResultMessage message = new RuntimePatchResultMessage(
                "r",
                RuntimePatchCommandMessage.READ_CURRENT,
                5,
                false,
                RuntimeClassFailureCode.AMBIGUOUS_CLASSLOADER,
                "ambiguous",
                null,
                List.of(descriptor()),
                0,
                0,
                RuntimeClassCaptureProvenance.NONE,
                "",
                "",
                "",
                new byte[0]
        );
        ByteBufferOutputStream output = new ByteBufferOutputStream();

        message.write(output);

        assertArrayEquals(AMBIGUOUS_GOLDEN, writtenBytes(output));
    }

    private static RuntimeClassDescriptor descriptor() {
        return new RuntimeClassDescriptor(
                new RuntimeClassId(UUID.fromString("00000000-0000-0000-0000-000000000001")),
                "B",
                "L",
                0x01020304,
                null,
                "S",
                true
        );
    }

    private static byte[] writtenBytes(ByteBufferOutputStream output) {
        ByteBuffer buffer = output.getBuffer().duplicate();
        buffer.flip();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }
}
