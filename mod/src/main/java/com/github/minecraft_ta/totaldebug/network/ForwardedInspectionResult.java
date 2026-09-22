package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Objects;

/**
 * An encoded inspection forwarded from the server to the client, gzip-compressed so a typical inspection fits one
 * payload. The client decompresses it with a hard bound and validates it before use.
 */
public record ForwardedInspectionResult(int transportId, String json) {
    public static final ResourceLocation MESSAGE_ID = ResourceLocation.fromNamespaceAndPath(
            TotalDebug.MOD_ID,
            "inspection_result_v1"
    );
    /** Compressed size bound; gzip adds a small overhead for incompressible input. */
    public static final int MAX_COMPRESSED_BYTES = InspectionCodec.MAX_WIRE_BYTES + 64 * 1024;

    public ForwardedInspectionResult {
        Objects.requireNonNull(json, "json");
    }

    public List<ForwardedCompanionPayload> toPayloads() {
        return ForwardedTransfer.toPayloads(MESSAGE_ID, this.transportId, ForwardedText.gzip(this.json),
                MAX_COMPRESSED_BYTES);
    }

    public static ForwardedTransfer.Chunk decodeChunk(ForwardedCompanionPayload payload) {
        return ForwardedTransfer.decodeChunk(payload, MESSAGE_ID, MAX_COMPRESSED_BYTES);
    }

    public static ForwardedTransfer.Assembler assembler() {
        return new ForwardedTransfer.Assembler(MAX_COMPRESSED_BYTES);
    }

    public static ForwardedInspectionResult fromTransfer(ForwardedTransfer.Completed completed) {
        return new ForwardedInspectionResult(completed.correlation(),
                ForwardedText.gunzip(completed.content(), InspectionCodec.MAX_WIRE_BYTES));
    }
}
