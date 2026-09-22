package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.storage.AtomicFiles;

import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Lazily prepares one immutable visual resource snapshot per active pack stack. */
final class InspectionResources {
    record Ready(Path archive, int layers) {}

    private final Path directory;
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    task ->
                            Thread.ofPlatform()
                                    .daemon()
                                    .name("inspection-resources")
                                    .unstarted(task));
    private List<PackResources> packs = List.of();
    private CompletableFuture<Ready> pending;
    private long attemptedAt;

    InspectionResources(Path directory) {
        this.directory = directory;
    }

    CompletableFuture<Ready> request(ResourceManager manager) {
        var current = manager.listPacks().toList();
        if (pending == null
                || !current.equals(packs)
                || pending.isCompletedExceptionally()
                        && System.nanoTime() - attemptedAt > 10_000_000_000L) {
            packs = current;
            attemptedAt = System.nanoTime();
            pending =
                    CompletableFuture.supplyAsync(
                            () -> {
                                try {
                                    return capture(manager, current);
                                } catch (IOException failure) {
                                    throw new IllegalStateException(
                                            "Unable to prepare item previews", failure);
                                }
                            },
                            worker);
        }
        return pending;
    }

    private Ready capture(ResourceManager manager, List<PackResources> expected)
            throws IOException {
        Files.createDirectories(directory);
        trimArchives();
        try (var files = Files.list(directory)) {
            long retained =
                    files.filter(this::ownedArchive)
                            .mapToLong(
                                    path -> {
                                        try {
                                            return Files.size(path);
                                        } catch (IOException failure) {
                                            return 512L * 1024 * 1024;
                                        }
                                    })
                            .sum();
            if (retained > 1536L * 1024 * 1024)
                throw new IOException("Preview cache is in use; close other inspectors and retry");
        }
        Path output = directory.resolve(UUID.randomUUID() + ".zip");
        int[] layerCount = {1};
        AtomicFiles.replace(
                output,
                staged -> {
                    try (var zip = new ZipOutputStream(Files.newOutputStream(staged))) {
                        zip.setLevel(1);
                        long total = 0;
                        Set<String> written = new HashSet<>();
                        for (String folder : List.of("models", "textures", "atlases")) {
                            for (var entry :
                                    manager.listResourceStacks(folder, id -> true).entrySet()) {
                                // Ordinary resources use their winning value. Atlas sources are
                                // additive.
                                var retained =
                                        folder.equals("atlases")
                                                ? entry.getValue()
                                                : List.of(entry.getValue().getLast());
                                layerCount[0] = Math.max(layerCount[0], retained.size());
                                int layer = 0;
                                for (var resource : retained) {
                                    if (!expected.equals(manager.listPacks().toList()))
                                        throw new IOException(
                                                "Resource packs changed during preview capture");

                                    String path =
                                            "layers/"
                                                    + layer++
                                                    + "/assets/"
                                                    + entry.getKey().getNamespace()
                                                    + "/"
                                                    + entry.getKey().getPath();
                                    if (!written.add(path)) continue;
                                    zip.putNextEntry(new ZipEntry(path));
                                    try (var input = resource.open()) {
                                        byte[] bytes = input.readNBytes(16 * 1024 * 1024 + 1);
                                        total += bytes.length;
                                        if (bytes.length > 16 * 1024 * 1024
                                                || total > 512L * 1024 * 1024)
                                            throw new IOException(
                                                    "Preview resource capture exceeds its size"
                                                            + " limit");
                                        zip.write(bytes);
                                    }
                                    zip.closeEntry();
                                }
                                var meta =
                                        manager.getResource(
                                                entry.getKey()
                                                        .withPath(
                                                                entry.getKey().getPath()
                                                                        + ".mcmeta"));
                                if (meta.isPresent()) {
                                    int metaLayer = expected.indexOf(meta.get().source());
                                    int imageLayer =
                                            expected.indexOf(entry.getValue().getLast().source());
                                    if (metaLayer >= imageLayer) {
                                        String path =
                                                "layers/"
                                                        + 0
                                                        + "/assets/"
                                                        + entry.getKey().getNamespace()
                                                        + "/"
                                                        + entry.getKey().getPath()
                                                        + ".mcmeta";
                                        if (written.add(path)) {
                                            zip.putNextEntry(new ZipEntry(path));
                                            try (var input = meta.get().open()) {
                                                byte[] bytes = input.readNBytes(1024 * 1024 + 1);
                                                total += bytes.length;
                                                if (bytes.length > 1024 * 1024
                                                        || total > 512L * 1024 * 1024)
                                                    throw new IOException(
                                                            "Preview metadata exceeds its size"
                                                                    + " limit");
                                                zip.write(bytes);
                                            }
                                            zip.closeEntry();
                                        }
                                    }
                                }
                            }
                        }
                        if (!expected.equals(manager.listPacks().toList()))
                            throw new IOException("Resource packs changed during preview capture");
                    }
                });
        return new Ready(output, layerCount[0]);
    }

    private void trimArchives() throws IOException {
        List<Path> archives;
        try (var files = Files.list(directory)) {
            archives =
                    files.filter(this::ownedArchive)
                            .sorted(
                                    Comparator.comparingLong(
                                                    (Path path) -> {
                                                        try {
                                                            return Files.getLastModifiedTime(path)
                                                                    .toMillis();
                                                        } catch (IOException failure) {
                                                            return 0L;
                                                        }
                                                    })
                                            .reversed())
                            .toList();
        }
        for (int index = 1; index < archives.size(); index++) {
            try {
                Files.deleteIfExists(archives.get(index));
            } catch (IOException inUse) {
                /* An open renderer can retain its immutable snapshot until the next preparation. */
            }
        }
    }

    private boolean ownedArchive(Path path) {
        return Files.isRegularFile(path)
                && path.getFileName().toString().matches("[0-9a-f-]{36}\\.zip");
    }
}
