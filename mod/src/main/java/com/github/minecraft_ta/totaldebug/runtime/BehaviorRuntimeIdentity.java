package com.github.minecraft_ta.totaldebug.runtime;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import net.minecraft.world.level.block.Block;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** World code compatibility, independent of cache paths and loader filesystem counters. */
public final class BehaviorRuntimeIdentity {
    private BehaviorRuntimeIdentity() { }

    public static String discover() throws IOException {
        return of(RuntimeSourceInventory.discover(TotalDebug.class, Block.class), Runtime.version().toString());
    }

    static String of(List<RuntimeSourceInventory.Source> sources, String javaVersion) throws IOException {
        var digest = RuntimeSourceContents.digest();
        RuntimeSourceContents.update(digest, "totaldebug-behavior-api-1");
        RuntimeSourceContents.update(digest, javaVersion);
        // Source order affects class ownership, so retain it while omitting physical paths.
        for (var source : sources) {
            String fingerprint = Files.isDirectory(source.path())
                    ? RuntimeSourceContents.directoryFingerprint(source.path())
                    : RuntimeSourceContents.archiveFingerprint(source.path());
            if (fingerprint == null) {
                throw new IOException("Cannot identify ambiguous runtime archive " + source.path());
            }
            RuntimeSourceContents.update(digest, Objects.requireNonNullElse(source.moduleName(), ""));
            RuntimeSourceContents.update(digest, fingerprint);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
