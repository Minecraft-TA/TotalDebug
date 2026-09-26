package com.github.minecraft_ta.totalDebugCompanion.catalog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class WorldsTest {
    @TempDir Path directory;

    @Test
    void readsTheNameTimeAndDatapacksOfEachWorld() throws Exception {
        Path saves = this.directory.resolve("saves");
        levelDat(saves.resolve("First"), "Survival", 1_000L, List.of("vanilla", "file/TotalDebug"), List.of("file/old"));
        levelDat(saves.resolve("Second"), "Creative", 5_000L, List.of("vanilla"), List.of());
        Files.createDirectories(saves.resolve("Broken"));
        Files.writeString(saves.resolve("Broken/level.dat"), "not gzip");

        List<Worlds.World> worlds = Worlds.list(this.directory);

        assertEquals(3, Worlds.count(this.directory));
        Worlds.World creative = worlds.stream().filter(world -> world.name().equals("Creative")).findFirst().orElseThrow();
        Worlds.World survival = worlds.stream().filter(world -> world.name().equals("Survival")).findFirst().orElseThrow();
        assertEquals(Instant.ofEpochMilli(5_000L), creative.lastPlayed());
        assertEquals(List.of("vanilla", "file/TotalDebug"), survival.enabledPacks());
        assertEquals(List.of("file/old"), survival.disabledPacks());
        assertFalse(survival.open());
        assertEquals("Broken", worlds.stream().filter(world -> world.directory().endsWith("Broken")).findFirst().orElseThrow().name(),
                "an unreadable level.dat keeps the folder's name");
    }

    /** Writes a level.dat as the game does: a gzipped compound with an empty name. */
    private static void levelDat(Path world, String name, long lastPlayed, List<String> enabled, List<String> disabled) throws IOException {
        Files.createDirectories(world);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(10);
            out.writeUTF("Data");
            out.writeByte(8);
            out.writeUTF("LevelName");
            out.writeUTF(name);
            out.writeByte(4);
            out.writeUTF("LastPlayed");
            out.writeLong(lastPlayed);
            out.writeByte(10);
            out.writeUTF("DataPacks");
            strings(out, "Enabled", enabled);
            strings(out, "Disabled", disabled);
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        try (OutputStream file = new GZIPOutputStream(Files.newOutputStream(world.resolve("level.dat")))) {
            file.write(bytes.toByteArray());
        }
    }

    private static void strings(DataOutputStream out, String key, List<String> values) throws IOException {
        out.writeByte(9);
        out.writeUTF(key);
        out.writeByte(values.isEmpty() ? 0 : 8);
        out.writeInt(values.size());
        for (String value : values) out.writeUTF(value);
    }
}
