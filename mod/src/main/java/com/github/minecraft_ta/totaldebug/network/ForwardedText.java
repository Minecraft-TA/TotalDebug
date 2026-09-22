package com.github.minecraft_ta.totaldebug.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Strict UTF-8 and bounded gzip conversions for forwarded documents. */
public final class ForwardedText {
    private ForwardedText() {
    }

    public static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Forwarded document is not valid UTF-8", exception);
        }
    }

    public static byte[] gzip(String text) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return output.toByteArray();
    }

    /** Decompresses at most {@code maxBytes}; a larger document is rejected rather than truncated. */
    public static String gunzip(byte[] compressed, int maxBytes) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream input = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] buffer = new byte[8_192];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (output.size() + read > maxBytes) {
                    throw new IllegalArgumentException("Forwarded document expands beyond " + maxBytes + " bytes");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Forwarded document is not valid gzip data", exception);
        }
        return decodeUtf8(output.toByteArray());
    }
}
