package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemModelId;
import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemRenderBackend;
import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemRenderRequest;
import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemRenderResourceRoot;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionAppearance;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Window-owned image work. Rendering and archive closure never block Swing. */
public final class InspectionPreviews implements AutoCloseable {
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    task ->
                            Thread.ofPlatform()
                                    .daemon()
                                    .name("inspection-previews")
                                    .unstarted(task));
    private ItemRenderBackend backend;
    private String archive = "";
    private volatile boolean closed;

    public CompletableFuture<Map<String, BufferedImage>> render(InspectionAppearance appearance) {
        if (closed || appearance == null || appearance.archive().isBlank())
            return CompletableFuture.completedFuture(Map.of());
        return CompletableFuture.supplyAsync(
                () -> {
                    if (closed) return Map.of();
                    try {
                        if (backend == null || !archive.equals(appearance.archive())) {
                            if (backend != null) {
                                backend.close();
                                backend = null;
                            }
                            archive = "";
                            var roots = new ArrayList<ItemRenderResourceRoot>();
                            for (int layer = 0; layer < appearance.layers(); layer++)
                                roots.add(
                                        ItemRenderResourceRoot.nested(
                                                Path.of(appearance.archive()), "layers/" + layer));
                            backend = ItemRenderBackend.openResourceRoots(roots);
                            archive = appearance.archive();
                        }
                        var images = new LinkedHashMap<String, BufferedImage>();
                        for (var entry : appearance.items().entrySet()) {
                            if (closed) break;
                            try {
                                images.put(
                                        entry.getKey(),
                                        backend.render(
                                                new ItemRenderRequest(
                                                        ItemModelId.parse(entry.getValue().model()),
                                                        128,
                                                        entry.getValue().tints())));
                            } catch (Exception unavailable) {
                                /* Unsupported models leave the explicit unavailable state in the view. */
                            }
                        }
                        return Map.copyOf(images);
                    } catch (Exception failure) {
                        throw new IllegalStateException("Unable to load item previews", failure);
                    }
                },
                worker);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        worker.execute(
                () -> {
                    try {
                        if (backend != null) backend.close();
                    } catch (Exception failure) {
                        System.getLogger(getClass().getName())
                                .log(
                                        System.Logger.Level.WARNING,
                                        "Unable to close preview resources",
                                        failure);
                    }
                });
        worker.shutdown();
    }
}
