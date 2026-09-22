package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResult;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionStatus;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForwardedTransferTest {
    private static final ResourceLocation OTHER = ResourceLocation.fromNamespaceAndPath(TotalDebug.MOD_ID, "other_v1");

    @Test
    void roundTripsTheCanonicalExecutionResult() {
        ForwardedExecutionResult original = new ForwardedExecutionResult(
                -1,
                ExecutionResult.completed("server output", null)
        );

        assertEquals(original, reassembleExecution(original.toPayloads()));
    }

    @Test
    void rejectsAnotherForwardedMessageId() {
        ForwardedCompanionPayload payload = new ForwardedCompanionPayload(OTHER, new byte[0]);

        assertThrows(IllegalArgumentException.class, () -> ForwardedExecutionResult.decodeChunk(payload));
    }

    @Test
    void rejectsTrailingBytes() {
        ForwardedCompanionPayload valid = new ForwardedExecutionResult(
                7,
                ExecutionResult.progress(ExecutionStatus.COMPILATION_COMPLETED)
        ).toPayloads().getFirst();
        byte[] body = Arrays.copyOf(valid.body(), valid.body().length + 1);

        assertThrows(
                IllegalArgumentException.class,
                () -> ForwardedExecutionResult.decodeChunk(new ForwardedCompanionPayload(valid.messageId(), body))
        );
    }

    @Test
    void chunksLargeResultsWithoutTheFormerCharacterCutoff() {
        String logs = "x".repeat(1_500_000);
        ForwardedExecutionResult original = new ForwardedExecutionResult(7, ExecutionResult.completed(logs, null));
        List<ForwardedCompanionPayload> payloads = original.toPayloads();
        assertTrue(payloads.size() > 1);
        assertTrue(payloads.stream().allMatch(payload -> payload.body().length <= ForwardedCompanionPayload.MAX_BODY_BYTES));

        ForwardedExecutionResult decoded = reassembleExecution(payloads);

        assertEquals(logs, decoded.result().logs().text());
        assertEquals(logs.length(), decoded.result().logs().totalCharacters());
        assertTrue(!decoded.result().logs().truncated());
    }

    @Test
    void rejectsInvalidUtf8BeforeParsingTheEnvelope() {
        ForwardedTransfer.Completed completed = new ForwardedTransfer.Completed(7, new byte[]{(byte) 0xFF});

        assertThrows(IllegalArgumentException.class, () -> ForwardedExecutionResult.fromTransfer(completed));
    }

    @Test
    void chunksAreBoundToTheirMessageSizeLimit() {
        byte[] content = new byte[ForwardedTransfer.MAX_CHUNK_BYTES + 10];
        List<ForwardedCompanionPayload> payloads = ForwardedTransfer.toPayloads(OTHER, 3, content, content.length);

        assertThrows(IllegalArgumentException.class,
                () -> ForwardedTransfer.decodeChunk(payloads.getFirst(), OTHER, ForwardedTransfer.MAX_CHUNK_BYTES));
        assertThrows(IllegalArgumentException.class,
                () -> ForwardedTransfer.toPayloads(OTHER, 3, content, content.length - 1));
        assertThrows(IllegalArgumentException.class,
                () -> ForwardedTransfer.toPayloads(OTHER, 3, new byte[0], 10));
    }

    @Test
    void assemblerKeepsCorrelationAndRejectsChangedMetadata() {
        byte[] content = new byte[ForwardedTransfer.MAX_CHUNK_BYTES * 2 + 5];
        Arrays.fill(content, (byte) 7);
        List<ForwardedCompanionPayload> payloads = ForwardedTransfer.toPayloads(OTHER, 42, content, content.length);
        ForwardedTransfer.Assembler assembler = new ForwardedTransfer.Assembler(content.length);

        List<ForwardedTransfer.Completed> completed = new ArrayList<>();
        for (ForwardedCompanionPayload payload : payloads) {
            assembler.accept(ForwardedTransfer.decodeChunk(payload, OTHER, content.length)).ifPresent(completed::add);
        }

        assertEquals(1, completed.size());
        assertEquals(42, completed.getFirst().correlation());
        assertArrayEquals(content, completed.getFirst().content());

        UUID transfer = UUID.randomUUID();
        assembler.accept(new ForwardedTransfer.Chunk(transfer, 1, 0, 2, 4, new byte[]{1, 2}));
        assertThrows(IllegalArgumentException.class,
                () -> assembler.accept(new ForwardedTransfer.Chunk(transfer, 2, 1, 2, 4, new byte[]{3, 4})));
    }

    @Test
    void gzipRoundTripsWithinItsBoundAndRejectsLargerDocuments() {
        String text = "{\"status\":\"OK\"}".repeat(1_000);
        byte[] compressed = ForwardedText.gzip(text);

        assertTrue(compressed.length < text.length());
        assertEquals(text, ForwardedText.gunzip(compressed, text.getBytes(StandardCharsets.UTF_8).length));
        assertThrows(IllegalArgumentException.class, () -> ForwardedText.gunzip(compressed, text.length() - 1));
        assertThrows(IllegalArgumentException.class, () -> ForwardedText.gunzip(new byte[]{1, 2, 3}, 100));
    }

    @Test
    void routerDispatchesByMessageIdAndRejectsDuplicateRoutes() {
        List<ResourceLocation> received = new ArrayList<>();
        ForwardedPayloadRouter router = new ForwardedPayloadRouter()
                .register(OTHER, payload -> received.add(payload.messageId()));

        router.accept(new ForwardedCompanionPayload(OTHER, new byte[]{1}));
        router.accept(new ForwardedCompanionPayload(ForwardedExecutionResult.MESSAGE_ID, new byte[]{1}));

        assertEquals(List.of(OTHER), received);
        assertThrows(IllegalStateException.class, () -> router.register(OTHER, payload -> { }));
    }

    private static ForwardedExecutionResult reassembleExecution(List<ForwardedCompanionPayload> payloads) {
        ForwardedTransfer.Assembler assembler = ForwardedExecutionResult.assembler();
        return payloads.stream()
                .map(ForwardedExecutionResult::decodeChunk)
                .map(assembler::accept)
                .flatMap(Optional::stream)
                .map(ForwardedExecutionResult::fromTransfer)
                .findFirst()
                .orElseThrow();
    }
}
