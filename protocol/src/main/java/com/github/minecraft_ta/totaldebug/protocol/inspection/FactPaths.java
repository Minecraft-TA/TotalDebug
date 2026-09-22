package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.StringJoiner;

/** Builds the {@code aspectId/factKey[/childKey]} paths used by statements and diffs. */
public final class FactPaths {
    public static final String DIAGNOSIS = "diagnosis";

    private FactPaths() {
    }

    public static String of(String aspectId, String... keys) {
        StringJoiner joiner = new StringJoiner("/");
        joiner.add(aspectId);
        for (String key : keys) {
            joiner.add(key);
        }
        return joiner.toString();
    }
}
