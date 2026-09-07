package com.github.minecraft_ta.totaldebug.protocol.behavior;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Shared, bounded wire encoding for SCNet and the Minecraft chunk transport. */
public final class DebugBehaviorCodec {
    public static final int MAX_REQUEST_BYTES = 4 * 1024 * 1024;
    public static final int MAX_RESULT_BYTES = 128 * 1024;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private DebugBehaviorCodec() { }

    public static byte[] encodeRequest(DebugBehaviorRequest request) {
        return encode(request, MAX_REQUEST_BYTES);
    }

    public static DebugBehaviorRequest decodeRequest(byte[] bytes) {
        return decode(bytes, MAX_REQUEST_BYTES, DebugBehaviorRequest.class);
    }

    public static byte[] encodeResult(DebugBehaviorResult result) {
        return encode(result, MAX_RESULT_BYTES);
    }

    public static DebugBehaviorResult decodeResult(byte[] bytes) {
        return decode(bytes, MAX_RESULT_BYTES, DebugBehaviorResult.class);
    }

    private static byte[] encode(Object value, int maxBytes) {
        byte[] bytes = GSON.toJson(Objects.requireNonNull(value, "value")).getBytes(StandardCharsets.UTF_8);
        checkSize(bytes, maxBytes);
        return bytes;
    }

    private static <T> T decode(byte[] bytes, int maxBytes, Class<T> type) {
        checkSize(bytes, maxBytes);
        try {
            String json = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            return Objects.requireNonNull(GSON.fromJson(json, type), "Behavior message is null");
        } catch (CharacterCodingException | RuntimeException exception) {
            throw new IllegalArgumentException("Invalid behavior message: " + exception.getMessage(), exception);
        }
    }

    private static void checkSize(byte[] bytes, int maxBytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new IllegalArgumentException("Behavior message must contain 1 to " + maxBytes + " bytes");
        }
    }
}
