package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class DebugBehaviorRequestAssemblerTest {
    @Test void fragmentedApplyRoundTripsTheMinecraftCodec() {
        var request = request("bundle".repeat(15_000));
        var assembler = new DebugBehaviorRequestAssembler();
        UUID player = UUID.randomUUID();
        Optional<DebugBehaviorRequest> result = Optional.empty();
        var chunks = DebugBehaviorRequestPayload.fragment(request);
        assertTrue(chunks.size() > 1);
        for (var chunk : chunks) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                DebugBehaviorRequestPayload.STREAM_CODEC.encode(buffer, chunk);
                assertTrue(buffer.readableBytes() < 32_767);
                var decoded = DebugBehaviorRequestPayload.STREAM_CODEC.decode(buffer);
                result = assembler.accept(player, decoded);
            } finally { buffer.release(); }
        }
        assertEquals(request, result.orElseThrow());
    }

    @Test void rejectsDuplicatesOutOfOrderChangedSizeAndDifferentRequestIds() {
        var chunks = DebugBehaviorRequestPayload.fragment(request("x".repeat(30_000)));
        var assembler = new DebugBehaviorRequestAssembler();
        UUID player = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, chunks.get(1)));
        assembler.accept(player, chunks.getFirst());
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, chunks.getFirst()));
        assembler.accept(player, chunks.getFirst());
        var wrongId = new DebugBehaviorRequestPayload(UUID.randomUUID(), chunks.get(1).totalBytes(), 1, chunks.get(1).body());
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, wrongId));
        assembler.accept(player, chunks.getFirst());
        var wrongSize = new DebugBehaviorRequestPayload(chunks.getFirst().requestId(), chunks.getFirst().totalBytes() + 1,
                0, chunks.getFirst().body());
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, wrongSize));
        assertTrue(assembler.expire().isEmpty());
    }

    @Test void rejectsOversizeAndInvalidChunkShapeBeforeAllocation() {
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequestPayload(UUID.randomUUID(),
                DebugBehaviorCodec.MAX_REQUEST_BYTES + 1, 0, new byte[DebugBehaviorRequestPayload.CHUNK_BYTES]));
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequestPayload(UUID.randomUUID(), 100, 0, new byte[99]));
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequestPayload(UUID.randomUUID(), 100, Integer.MAX_VALUE, new byte[100]));
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorRequestPayload.fragment(request("x".repeat(DebugBehaviorCodec.MAX_REQUEST_BYTES))));
    }

    @Test void rejectsCorruptJsonAndCorrelationIdMismatch() {
        var assembler = new DebugBehaviorRequestAssembler();
        UUID player = UUID.randomUUID();
        var request = new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.PREPARE, null, null, null, null);
        byte[] bytes = DebugBehaviorCodec.encodeRequest(request);
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player,
                new DebugBehaviorRequestPayload(UUID.randomUUID(), bytes.length, 0, bytes)));
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player,
                new DebugBehaviorRequestPayload(UUID.randomUUID(), 1, 0, new byte[]{'!'})));
    }

    @Test void timeoutReleasesBudgetAndCannotResumeAnExpiredTransfer() {
        var clock = new AtomicLong();
        var assembler = new DebugBehaviorRequestAssembler(clock::get);
        var chunks = DebugBehaviorRequestPayload.fragment(request("x".repeat(30_000)));
        UUID player = UUID.randomUUID();
        assembler.accept(player, chunks.getFirst());
        clock.set(DebugBehaviorRequestAssembler.TIMEOUT_NANOS);
        assertEquals(java.util.List.of(new DebugBehaviorRequestAssembler.Expired(player, chunks.getFirst().requestId())), assembler.expire());
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, chunks.get(1)));
        assembler.accept(player, chunks.getFirst());
        clock.addAndGet(DebugBehaviorRequestAssembler.TIMEOUT_NANOS);
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(player, chunks.get(1)));
    }

    @Test void globalBudgetIsBoundedAndClearReleasesIt() {
        var assembler = new DebugBehaviorRequestAssembler();
        UUID firstPlayer = UUID.randomUUID();
        var chunk = new DebugBehaviorRequestPayload(UUID.randomUUID(), DebugBehaviorCodec.MAX_REQUEST_BYTES,
                0, new byte[DebugBehaviorRequestPayload.CHUNK_BYTES]);
        assembler.accept(firstPlayer, chunk);
        for (int i = 1; i < 8; i++) assembler.accept(UUID.randomUUID(), chunk);
        assertThrows(IllegalArgumentException.class, () -> assembler.accept(UUID.randomUUID(), chunk));
        assembler.clear(firstPlayer);
        assembler.accept(UUID.randomUUID(), chunk);
        assembler.clear();
        assembler.accept(firstPlayer, chunk);
    }

    private static DebugBehaviorRequest request(String bundle) {
        UUID id = UUID.randomUUID();
        var definition = new DebugBehaviorDefinition(id, "Name", DebugBehaviorDefinition.Kind.BLOCK,
                "class Behavior {}", "Behavior", bundle, "runtime");
        return new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.APPLY, id, definition, UUID.randomUUID(), "inventory");
    }
}
