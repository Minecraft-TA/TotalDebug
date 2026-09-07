package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;

/** One ordered transfer per player, with a fixed server-wide allocation limit. */
public final class DebugBehaviorRequestAssembler {
    static final long TIMEOUT_NANOS = java.time.Duration.ofSeconds(30).toNanos();
    static final int MAX_PENDING_BYTES = 32 * 1024 * 1024;
    static final int MAX_PENDING_PLAYERS = 16;
    private final Map<UUID, Transfer> transfers = new HashMap<>();
    private final LongSupplier clock;
    private int pendingBytes;

    public DebugBehaviorRequestAssembler() { this(System::nanoTime); }
    DebugBehaviorRequestAssembler(LongSupplier clock) { this.clock = clock; }

    public synchronized Optional<DebugBehaviorRequest> accept(UUID playerId, DebugBehaviorRequestPayload chunk) {
        Transfer transfer = this.transfers.get(playerId);
        if (transfer != null && this.clock.getAsLong() - transfer.started >= TIMEOUT_NANOS) {
            clear(playerId);
            throw new IllegalArgumentException("Behavior request transfer timed out");
        }
        if (transfer == null) {
            if (chunk.chunkIndex() != 0) throw new IllegalArgumentException("Behavior transfer must start with chunk zero");
            if (this.transfers.size() >= MAX_PENDING_PLAYERS
                    || this.pendingBytes + chunk.totalBytes() > MAX_PENDING_BYTES) {
                throw new IllegalArgumentException("Server behavior request transfer capacity is full");
            }
            transfer = new Transfer(chunk.requestId(), chunk.totalBytes(), this.clock.getAsLong());
            this.transfers.put(playerId, transfer);
            this.pendingBytes += chunk.totalBytes();
        }
        try {
            if (!transfer.requestId.equals(chunk.requestId()) || transfer.bytes.length != chunk.totalBytes()
                    || transfer.nextChunk != chunk.chunkIndex()) {
                throw new IllegalArgumentException("Behavior request chunks changed id, size, or order");
            }
            byte[] bytes = chunk.body();
            System.arraycopy(bytes, 0, transfer.bytes, transfer.offset, bytes.length);
            transfer.offset += bytes.length;
            transfer.nextChunk++;
            if (transfer.offset < transfer.bytes.length) return Optional.empty();
            clear(playerId);
            DebugBehaviorRequest request = DebugBehaviorCodec.decodeRequest(transfer.bytes);
            if (!request.requestId().equals(chunk.requestId())) {
                throw new IllegalArgumentException("Behavior request correlation id does not match its transfer");
            }
            return Optional.of(request);
        } catch (RuntimeException exception) {
            clear(playerId);
            throw exception;
        }
    }

    public synchronized List<Expired> expire() {
        long now = this.clock.getAsLong();
        List<Expired> expired = this.transfers.entrySet().stream()
                .filter(entry -> now - entry.getValue().started >= TIMEOUT_NANOS)
                .map(entry -> new Expired(entry.getKey(), entry.getValue().requestId)).toList();
        expired.forEach(entry -> clear(entry.playerId()));
        return expired;
    }

    public synchronized void clear(UUID playerId) {
        Transfer transfer = this.transfers.remove(playerId);
        if (transfer != null) this.pendingBytes -= transfer.bytes.length;
    }

    public synchronized void clear() { this.transfers.clear(); this.pendingBytes = 0; }

    public record Expired(UUID playerId, UUID requestId) { }

    private static final class Transfer {
        private final UUID requestId;
        private final byte[] bytes;
        private final long started;
        private int offset;
        private int nextChunk;
        private Transfer(UUID requestId, int totalBytes, long started) {
            this.requestId = requestId;
            this.bytes = new byte[totalBytes];
            this.started = started;
        }
    }
}
