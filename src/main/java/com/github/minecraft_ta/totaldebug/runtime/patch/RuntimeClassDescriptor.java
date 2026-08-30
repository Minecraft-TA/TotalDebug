package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.util.Objects;

public record RuntimeClassDescriptor(
        RuntimeClassId id,
        String binaryName,
        String classLoaderName,
        int classLoaderIdentityHash,
        String moduleName,
        String codeSource,
        boolean modifiable
) {
    public RuntimeClassDescriptor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(binaryName, "binaryName");
        Objects.requireNonNull(classLoaderName, "classLoaderName");
    }
}
