package com.github.minecraft_ta.totaldebug.protocol.inspection;

/** What an inspection statement or fact rests on. */
public enum EvidenceKind {
    /** Read directly from the current state. */
    CURRENT_FACT,
    /** A status the inspected object itself reports. */
    REPORTED_REASON,
    /** Computed from current state under a known rule, for example a simulated transfer. */
    DERIVED_RESULT,
    /** Seen happen during a recording. */
    OBSERVED_BEHAVIOR,
    /** Plausible, but the full conditions are unknown. */
    POSSIBLE_EXPLANATION
}
