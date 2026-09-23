package com.github.minecraft_ta.totaldebug.inspection;

import java.util.concurrent.TimeUnit;

/** Bounds that keep one inspection cheap enough to build inside a server tick. */
public final class InspectionLimits {
    public static final int MAX_ASPECTS = 32;
    public static final int MAX_FACTS_PER_ASPECT = 256;
    public static final int MAX_CHILDREN_PER_FACT = 64;
    public static final int MAX_SLOTS = 256;
    public static final int MAX_PROBES = 512;
    public static final int MAX_VALUE_CHARACTERS = 1_024;
    /** One server tick. Warm inspections take a few milliseconds; the first one also pays for class loading. */
    public static final long TIME_BUDGET_NANOS = TimeUnit.MILLISECONDS.toNanos(50);

    private InspectionLimits() {
    }

    /** Shortens display text to the value limit, marking the cut. */
    public static String clip(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= MAX_VALUE_CHARACTERS) {
            return text;
        }
        return text.substring(0, MAX_VALUE_CHARACTERS - 1) + "…";
    }
}
