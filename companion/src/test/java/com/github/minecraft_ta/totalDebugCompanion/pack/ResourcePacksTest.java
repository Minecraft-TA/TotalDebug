package com.github.minecraft_ta.totalDebugCompanion.pack;

import com.github.minecraft_ta.totaldebug.protocol.message.PackStackPayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourcePacksTest {
    @TempDir Path directory;

    @Test
    void withoutAGameOptionsNameTheEnabledPacksHighestFirst() throws Exception {
        Path folder = this.directory.resolve("resourcepacks");
        Files.createDirectories(folder.resolve("TotalDebug"));
        Files.writeString(folder.resolve("TotalDebug/pack.mcmeta"), "{}");
        Files.writeString(folder.resolve("Faithful.zip"), "zip");
        Files.createDirectories(folder.resolve("Unpacked"));
        Files.writeString(folder.resolve("Unpacked/pack.mcmeta"), "{}");
        Files.createDirectories(folder.resolve("notes"));
        Files.writeString(this.directory.resolve("options.txt"),
                "resourcePacks:[\"vanilla\",\"mod_resources\",\"file/Faithful.zip\",\"file/TotalDebug\"]\n");

        List<ResourcePacks.Pack> packs = ResourcePacks.list(this.directory, null);

        assertEquals(List.of("file/TotalDebug", "file/Faithful.zip", "mod_resources", "vanilla", "file/Unpacked"),
                packs.stream().map(ResourcePacks.Pack::id).toList());
        assertTrue(packs.getFirst().managed());
        assertEquals("Faithful", packs.get(1).title());
        assertEquals(folder.resolve("Faithful.zip"), packs.get(1).source());
        assertNull(packs.get(2).source(), "the game builds the mods' pack itself");
        assertFalse(packs.getLast().enabled(), "a folder that is not enabled is still listed");
    }

    @Test
    void aRunningGameNamesItsOwnPacks() throws Exception {
        PackStackPayload stack = new PackStackPayload(34, 48, List.of(
                new PackStackPayload.Pack("vanilla", "Default", ""),
                new PackStackPayload.Pack(ResourceEdits.PACK_ID, "TotalDebug", this.directory.resolve("resourcepacks/TotalDebug").toString()),
                new PackStackPayload.Pack(ResourcePacks.TRIED_ID, "TotalDebug, in the game only", "")), List.of());

        List<ResourcePacks.Pack> packs = ResourcePacks.list(this.directory, stack);

        assertEquals(List.of(ResourcePacks.TRIED_ID, ResourceEdits.PACK_ID, "vanilla"), packs.stream().map(ResourcePacks.Pack::id).toList());
        assertTrue(packs.getFirst().tried());
    }
}
