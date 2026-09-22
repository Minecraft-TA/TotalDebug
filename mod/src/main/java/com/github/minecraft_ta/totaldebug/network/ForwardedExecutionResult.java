package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResult;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionResultCodec;
import net.minecraft.resources.ResourceLocation;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/** One canonical execution result forwarded from a server to the client, correlated by script id. */
public record ForwardedExecutionResult(int scriptId, ExecutionResult result) {
    public static final ResourceLocation MESSAGE_ID = ResourceLocation.fromNamespaceAndPath(
            TotalDebug.MOD_ID,
            "execution_result_v1"
    );
    public static final int MAX_TOTAL_BYTES = ExecutionResultCodec.MAX_WIRE_BYTES;

    public ForwardedExecutionResult {
        Objects.requireNonNull(result, "result");
    }

    public List<ForwardedCompanionPayload> toPayloads() {
        byte[] json = ExecutionResultCodec.encode(this.result).json().getBytes(StandardCharsets.UTF_8);
        return ForwardedTransfer.toPayloads(MESSAGE_ID, this.scriptId, json, MAX_TOTAL_BYTES);
    }

    public static ForwardedTransfer.Chunk decodeChunk(ForwardedCompanionPayload payload) {
        return ForwardedTransfer.decodeChunk(payload, MESSAGE_ID, MAX_TOTAL_BYTES);
    }

    public static ForwardedTransfer.Assembler assembler() {
        return new ForwardedTransfer.Assembler(MAX_TOTAL_BYTES);
    }

    public static ForwardedExecutionResult fromTransfer(ForwardedTransfer.Completed completed) {
        String json = ForwardedText.decodeUtf8(completed.content());
        return new ForwardedExecutionResult(completed.correlation(), ExecutionResultCodec.decode(json));
    }
}
