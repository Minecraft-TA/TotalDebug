package com.github.minecraft_ta.totaldebug.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class BehaviorRuntimeIdentityTest {
    @TempDir Path directory;

    @Test
    void relocationAndArchiveMetadataDoNotChangeCompatibility() throws Exception {
        Path classes = Files.createDirectories(this.directory.resolve("classes"));
        Files.write(classes.resolve("Hook.class"), new byte[]{1, 2, 3});
        String unpacked = identity(classes, "21");
        Path archive = this.directory.resolve("runtime.jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            var entry = new ZipEntry("Hook.class");
            entry.setTime(1234567);
            zip.putNextEntry(entry);
            zip.write(new byte[]{1, 2, 3});
            zip.closeEntry();
        }
        assertEquals(unpacked, identity(archive, "21"));
        Path moved = this.directory.resolve("moved.jar");
        Files.copy(archive, moved);
        assertEquals(unpacked, identity(moved, "21"));
    }

    @Test
    void changedClassBytesAndJavaRuntimeRequireRecompile() throws Exception {
        Path classes = Files.createDirectories(this.directory.resolve("classes"));
        Files.write(classes.resolve("Hook.class"), new byte[]{1, 2, 3});
        String original = identity(classes, "21");
        assertNotEquals(original, identity(classes, "22"));
        Files.write(classes.resolve("Hook.class"), new byte[]{1, 2, 4});
        assertNotEquals(original, identity(classes, "21"));
    }

    private static String identity(Path path, String javaVersion) throws Exception {
        return BehaviorRuntimeIdentity.of(List.of(new RuntimeSourceInventory.Source(path, "test")), javaVersion);
    }
}
