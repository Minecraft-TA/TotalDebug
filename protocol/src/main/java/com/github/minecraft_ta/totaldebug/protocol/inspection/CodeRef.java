package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.github.minecraft_ta.totaldebug.protocol.navigation.SourceTargetKind;
import java.util.Objects;

/** A runtime class, or one member of it, using the source-navigation target codes. */
public record CodeRef(String binaryName, int targetKind, String identifier) {
    public CodeRef {
        Objects.requireNonNull(binaryName, "binaryName");
        if (binaryName.isEmpty() || binaryName.length() > 1_024) {
            throw new IllegalArgumentException("Invalid binary name");
        }
        if (targetKind != SourceTargetKind.WHOLE_CLASS && targetKind != SourceTargetKind.FIELD
                && targetKind != SourceTargetKind.METHOD) {
            throw new IllegalArgumentException("Unknown source target kind: " + targetKind);
        }
        identifier = Objects.requireNonNullElse(identifier, "");
        if ((targetKind == SourceTargetKind.WHOLE_CLASS) != identifier.isEmpty()) {
            throw new IllegalArgumentException("Only member targets carry an identifier");
        }
    }

    public static CodeRef ofClass(String binaryName) {
        return new CodeRef(binaryName, SourceTargetKind.WHOLE_CLASS, "");
    }

    public static CodeRef ofMethod(String binaryName, String nameAndDescriptor) {
        return new CodeRef(binaryName, SourceTargetKind.METHOD, nameAndDescriptor);
    }
}
