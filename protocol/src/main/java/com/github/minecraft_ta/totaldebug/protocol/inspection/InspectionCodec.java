package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Deliberately below the Minecraft forwarding limit; this prototype needs no chunking. */
public final class InspectionCodec {
    public static final int MAX_BYTES = 256 * 1024;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private InspectionCodec() {}

    public static String encode(Object value) {
        return checked(GSON.toJson(Objects.requireNonNull(value)));
    }

    public static <T> T decode(String json, Class<T> type) {
        return Objects.requireNonNull(GSON.fromJson(checked(json), type));
    }

    private static String checked(String json) {
        if (json == null
                || json.length() > MAX_BYTES
                || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Inspection exceeds message limit");
        return json;
    }
}
