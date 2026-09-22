package com.github.minecraft_ta.totaldebug.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Chunks one byte document across Minecraft's clientbound payload limit and reassembles it on the client.
 * Each document carries a message id, which selects its consumer, and a correlation id chosen by that consumer.
 */
public final class ForwardedTransfer {
    private static final int CHUNK_METADATA_BYTES = 2 * Long.BYTES
            + Integer.BYTES
            + 1 // chunk index VarInt
            + 1 // chunk count VarInt
            + 4 // total byte count VarInt
            + 3; // chunk length VarInt
    static final int MAX_CHUNK_BYTES = ForwardedCompanionPayload.MAX_BODY_BYTES - CHUNK_METADATA_BYTES;
    static final int MAX_PENDING_TRANSFERS = 16;

    private ForwardedTransfer() {
    }

    public static List<ForwardedCompanionPayload> toPayloads(
            ResourceLocation messageId,
            int correlation,
            byte[] content,
            int maxTotalBytes
    ) {
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(content, "content");
        if (content.length < 1 || content.length > maxTotalBytes) {
            throw new IllegalArgumentException("Forwarded document size is outside 1.." + maxTotalBytes + ": "
                    + content.length);
        }
        int chunkCount = (content.length + MAX_CHUNK_BYTES - 1) / MAX_CHUNK_BYTES;
        UUID transferId = UUID.randomUUID();
        List<ForwardedCompanionPayload> payloads = new ArrayList<>(chunkCount);
        for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
            int start = chunkIndex * MAX_CHUNK_BYTES;
            int end = Math.min(content.length, start + MAX_CHUNK_BYTES);
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buffer.writeUUID(transferId);
                buffer.writeInt(correlation);
                buffer.writeVarInt(chunkIndex);
                buffer.writeVarInt(chunkCount);
                buffer.writeVarInt(content.length);
                buffer.writeByteArray(Arrays.copyOfRange(content, start, end));
                byte[] body = new byte[buffer.readableBytes()];
                buffer.readBytes(body);
                payloads.add(new ForwardedCompanionPayload(messageId, body));
            } finally {
                buffer.release();
            }
        }
        return List.copyOf(payloads);
    }

    public static Chunk decodeChunk(ForwardedCompanionPayload payload, ResourceLocation messageId, int maxTotalBytes) {
        Objects.requireNonNull(payload, "payload");
        if (!messageId.equals(payload.messageId())) {
            throw new IllegalArgumentException("Unsupported forwarded companion message: " + payload.messageId());
        }
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.body()));
        Chunk chunk;
        try {
            UUID transferId = buffer.readUUID();
            int correlation = buffer.readInt();
            int chunkIndex = buffer.readVarInt();
            int chunkCount = buffer.readVarInt();
            int totalBytes = buffer.readVarInt();
            byte[] content = buffer.readByteArray(MAX_CHUNK_BYTES);
            if (buffer.isReadable()) {
                throw new IllegalArgumentException("Forwarded chunk contains trailing bytes");
            }
            chunk = new Chunk(transferId, correlation, chunkIndex, chunkCount, totalBytes, content);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Malformed forwarded chunk", exception);
        } finally {
            buffer.release();
        }
        chunk.requireWithin(maxTotalBytes);
        return chunk;
    }

    public record Chunk(
            UUID transferId,
            int correlation,
            int chunkIndex,
            int chunkCount,
            int totalBytes,
            byte[] content
    ) {
        public Chunk {
            Objects.requireNonNull(transferId, "transferId");
            content = Arrays.copyOf(Objects.requireNonNull(content, "content"), content.length);
            if (chunkCount < 1 || chunkIndex < 0 || chunkIndex >= chunkCount) {
                throw new IllegalArgumentException("Invalid forwarded chunk index");
            }
            if (totalBytes < 1) {
                throw new IllegalArgumentException("Invalid forwarded byte count: " + totalBytes);
            }
            if (content.length < 1 || content.length > MAX_CHUNK_BYTES
                    || chunkCount > totalBytes
                    || (long) chunkCount * MAX_CHUNK_BYTES < totalBytes) {
                throw new IllegalArgumentException("Invalid forwarded chunk size: " + content.length);
            }
        }

        void requireWithin(int maxTotalBytes) {
            if (this.totalBytes > maxTotalBytes
                    || this.chunkCount > (maxTotalBytes + MAX_CHUNK_BYTES - 1) / MAX_CHUNK_BYTES) {
                throw new IllegalArgumentException("Forwarded document exceeds " + maxTotalBytes + " bytes");
            }
        }

        @Override
        public byte[] content() {
            return Arrays.copyOf(this.content, this.content.length);
        }
    }

    public record Completed(int correlation, byte[] content) {
        public Completed {
            content = Arrays.copyOf(Objects.requireNonNull(content, "content"), content.length);
        }

        @Override
        public byte[] content() {
            return Arrays.copyOf(this.content, this.content.length);
        }
    }

    /** Reassembles chunks of one message id, bounding pending transfers and their total size. */
    public static final class Assembler {
        private final int maxTotalBytes;
        private final long maxPendingBytes;
        private final Map<UUID, Transfer> transfers = new LinkedHashMap<>();
        private long pendingBytes;

        public Assembler(int maxTotalBytes) {
            if (maxTotalBytes < 1) {
                throw new IllegalArgumentException("maxTotalBytes must be positive");
            }
            this.maxTotalBytes = maxTotalBytes;
            this.maxPendingBytes = (long) maxTotalBytes * 2;
        }

        public synchronized Optional<Completed> accept(Chunk chunk) {
            Objects.requireNonNull(chunk, "chunk");
            chunk.requireWithin(this.maxTotalBytes);
            Transfer transfer = this.transfers.get(chunk.transferId());
            if (transfer == null) {
                while (!this.transfers.isEmpty()
                        && (this.transfers.size() == MAX_PENDING_TRANSFERS
                        || this.pendingBytes + chunk.totalBytes() > this.maxPendingBytes)) {
                    remove(this.transfers.keySet().iterator().next());
                }
                transfer = new Transfer(chunk);
                this.transfers.put(chunk.transferId(), transfer);
                this.pendingBytes += chunk.totalBytes();
            }
            Optional<byte[]> completed;
            try {
                completed = transfer.accept(chunk);
            } catch (RuntimeException exception) {
                remove(chunk.transferId());
                throw exception;
            }
            if (completed.isEmpty()) {
                return Optional.empty();
            }
            remove(chunk.transferId());
            return Optional.of(new Completed(chunk.correlation(), completed.orElseThrow()));
        }

        public synchronized void clear() {
            this.transfers.clear();
            this.pendingBytes = 0;
        }

        private void remove(UUID transferId) {
            Transfer removed = this.transfers.remove(transferId);
            if (removed != null) {
                this.pendingBytes -= removed.totalBytes;
            }
        }
    }

    private static final class Transfer {
        private final int correlation;
        private final int totalBytes;
        private final byte[][] chunks;
        private int receivedChunks;
        private int receivedBytes;

        private Transfer(Chunk first) {
            this.correlation = first.correlation();
            this.totalBytes = first.totalBytes();
            this.chunks = new byte[first.chunkCount()][];
        }

        private Optional<byte[]> accept(Chunk chunk) {
            if (chunk.correlation() != this.correlation
                    || chunk.totalBytes() != this.totalBytes
                    || chunk.chunkCount() != this.chunks.length) {
                throw new IllegalArgumentException("Forwarded transfer metadata changed between chunks");
            }
            byte[] content = chunk.content();
            byte[] existing = this.chunks[chunk.chunkIndex()];
            if (existing != null) {
                if (!Arrays.equals(existing, content)) {
                    throw new IllegalArgumentException("Forwarded chunk was replaced with different bytes");
                }
                return Optional.empty();
            }
            if ((long) this.receivedBytes + content.length > this.totalBytes) {
                throw new IllegalArgumentException("Forwarded chunks exceed the declared byte count");
            }
            this.chunks[chunk.chunkIndex()] = content;
            this.receivedChunks++;
            this.receivedBytes += content.length;
            if (this.receivedChunks != this.chunks.length) {
                return Optional.empty();
            }
            if (this.receivedBytes != this.totalBytes) {
                throw new IllegalArgumentException("Forwarded chunks do not match the declared byte count");
            }
            byte[] joined = new byte[this.totalBytes];
            int offset = 0;
            for (byte[] part : this.chunks) {
                System.arraycopy(part, 0, joined, offset, part.length);
                offset += part.length;
            }
            return Optional.of(joined);
        }
    }
}
