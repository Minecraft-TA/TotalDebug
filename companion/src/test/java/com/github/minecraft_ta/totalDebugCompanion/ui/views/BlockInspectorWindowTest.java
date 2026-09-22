package com.github.minecraft_ta.totalDebugCompanion.ui.views;

import static org.junit.jupiter.api.Assertions.*;

import com.github.minecraft_ta.totalDebugCompanion.inspection.WorldInspectionService;
import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totalDebugCompanion.session.CompanionProfile;
import com.github.minecraft_ta.totalDebugCompanion.storage.InstanceState;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.BorderLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;

class BlockInspectorWindowTest {
    @TempDir Path directory;

    @Test
    void changingFaceReplacesAnOutstandingRequestWithoutShowingAWindow() throws Exception {
        var requests = new ArrayList<InspectionRequest>();
        var project =
                new ProjectScope(
                        new Object(),
                        new CompanionProfile("ui", directory, directory),
                        InstanceState.inMemory());
        try (var service =
                new WorldInspectionService(
                        () -> project,
                        request -> {
                            requests.add(request);
                            return true;
                        })) {
            var holder = new AtomicReference<BlockInspectorWindow>();
            try {
                SwingUtilities.invokeAndWait(
                        () -> {
                            var context =
                                    new EditorContext(
                                            null, null, null, project, null, null, null, null, null,
                                            null, null);
                            var window = new BlockInspectorWindow(null, service, context);
                            holder.set(window);
                            var north =
                                    new BlockTarget(
                                            UUID.randomUUID().toString(),
                                            "minecraft:overworld",
                                            0,
                                            64,
                                            0,
                                            BlockTarget.Face.NORTH);
                            window.selectTarget(north);
                            window.selectTarget(north.withFace(BlockTarget.Face.WEST));
                            assertEquals(2, requests.size());
                            assertFalse(window.isVisible());
                            service.received(
                                    new InspectionResult(
                                            requests.getFirst().id(),
                                            BlockInspectorPreview.capture(north, false),
                                            ""));
                            service.received(
                                    new InspectionResult(
                                            requests.getLast().id(),
                                            BlockInspectorPreview.capture(
                                                    north.withFace(BlockTarget.Face.WEST), false),
                                            ""));
                        });
                SwingUtilities.invokeAndWait(
                        () -> {
                            var window = holder.get();
                            assertFalse(window.isVisible());
                            window.getRootPane()
                                    .getActionMap()
                                    .get("refreshInspection")
                                    .actionPerformed(null);
                            service.received(
                                    InspectionResult.failed(
                                            requests.getLast().id(), "World changed"));
                        });
                SwingUtilities.invokeAndWait(
                        () -> {
                            var window = holder.get();
                            window.showLast();
                            var layout = (BorderLayout) window.getContentPane().getLayout();
                            assertEquals(
                                    "World changed",
                                    ((JLabel) layout.getLayoutComponent(BorderLayout.SOUTH))
                                            .getText());
                        });
            } finally {
                SwingUtilities.invokeAndWait(
                        () -> {
                            if (holder.get() != null) holder.get().dispose();
                        });
                project.retire();
                project.close();
            }
        }
    }
}
