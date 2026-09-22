package com.github.minecraft_ta.totaldebug.client.inspection;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

class InspectionResourcesTest {
    @TempDir Path directory;

    @Test
    void capturesWinningTexturesAndOrderedAtlasLayersWithoutLowerMetadata() throws Exception {
        Path base = directory.resolve("base"),
                override = directory.resolve("override"),
                metadata = directory.resolve("metadata");
        String texture = "assets/example/textures/item/tool.png";
        put(base, texture, "base");
        put(override, texture, "override");
        put(base, texture + ".mcmeta", "{\"animation\":{\"frames\":[1]}}");
        put(base, "assets/minecraft/atlases/blocks.json", "{\"sources\":[1]}");
        put(override, "assets/minecraft/atlases/blocks.json", "{\"sources\":[2]}");
        Files.createDirectories(metadata);
        var snapshots = new InspectionResources(directory.resolve("snapshots"));
        try (var manager = manager(base, override, metadata)) {
            var future = snapshots.request(manager);
            assertSame(future, snapshots.request(manager));
            var capture = future.get(10, TimeUnit.SECONDS);
            assertEquals(2, capture.layers());
            try (var zip = new ZipFile(capture.archive().toFile())) {
                assertEquals("override", read(zip, "layers/0/" + texture));
                assertNull(zip.getEntry("layers/0/" + texture + ".mcmeta"));
                assertEquals(
                        "{\"sources\":[1]}",
                        read(zip, "layers/0/assets/minecraft/atlases/blocks.json"));
                assertEquals(
                        "{\"sources\":[2]}",
                        read(zip, "layers/1/assets/minecraft/atlases/blocks.json"));
            }
        }
        put(metadata, texture + ".mcmeta", "{\"animation\":{\"frames\":[0]}}");
        try (var manager = manager(base, override, metadata)) {
            var capture = snapshots.request(manager).get(10, TimeUnit.SECONDS);
            try (var zip = new ZipFile(capture.archive().toFile())) {
                assertEquals(
                        "{\"animation\":{\"frames\":[0]}}",
                        read(zip, "layers/0/" + texture + ".mcmeta"));
            }
        }
    }

    @Test
    void repeatedPackReloadsRetainOnlyRecentArchives() throws Exception {
        Path pack = directory.resolve("pack");
        put(pack, "assets/example/models/item/test.json", "{}");
        var snapshots = new InspectionResources(directory.resolve("snapshots"));
        for (int i = 0; i < 4; i++)
            try (var manager = manager(pack)) {
                snapshots.request(manager).get(10, TimeUnit.SECONDS);
            }
        try (var files = Files.list(directory.resolve("snapshots"))) {
            assertEquals(2, files.count());
        }
    }

    private static MultiPackResourceManager manager(Path... roots) {
        return new MultiPackResourceManager(
                PackType.CLIENT_RESOURCES,
                Arrays.stream(roots)
                        .map(
                                root ->
                                        (PackResources)
                                                new PathPackResources(
                                                        new PackLocationInfo(
                                                                root.getFileName().toString(),
                                                                Component.literal("Test"),
                                                                PackSource.DEFAULT,
                                                                Optional.empty()),
                                                        root))
                        .toList());
    }

    private static void put(Path root, String path, String contents) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    private static String read(ZipFile zip, String path) throws Exception {
        try (var input = zip.getInputStream(zip.getEntry(path))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
