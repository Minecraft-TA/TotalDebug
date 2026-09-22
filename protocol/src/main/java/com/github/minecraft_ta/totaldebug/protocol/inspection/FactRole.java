package com.github.minecraft_ta.totaldebug.protocol.inspection;

/** How a fact takes part in comparisons. */
public enum FactRole {
    /** Ordinary state, compared in every diff. */
    STATE,
    /** Changes from tick to tick, such as progress or cooldowns. Hidden when comparing two subjects. */
    VOLATILE,
    /** Describes where the subject is. Ignored when comparing two different subjects. */
    IDENTITY
}
