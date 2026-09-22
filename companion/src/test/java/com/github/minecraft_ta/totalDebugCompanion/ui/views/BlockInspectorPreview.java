package com.github.minecraft_ta.totalDebugCompanion.ui.views;

import com.github.minecraft_ta.totalDebugCompanion.inspection.WorldInspectionService;
import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemRenderBackend;
import com.github.minecraft_ta.totalDebugCompanion.itemrender.ItemRenderRequest;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection.BlockInspectionPanel;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockInspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

/** Deterministic states shown by the normal inspector window, without a connected game. */
public final class BlockInspectorPreview {
    private BlockInspectorPreview() {}

    public static BlockInspectorWindow open(MainWindow owner, boolean storage) {
        var serviceRef = new AtomicReference<WorldInspectionService>();
        var service =
                new WorldInspectionService(
                        () -> owner.editorContext().project(),
                        request -> {
                            SwingUtilities.invokeLater(
                                    () ->
                                            serviceRef
                                                    .get()
                                                    .received(
                                                            new InspectionResult(
                                                                    request.id(),
                                                                    capture(
                                                                            request.target(),
                                                                            storage),
                                                                    "")));
                            return true;
                        });
        serviceRef.set(service);
        var window = new BlockInspectorWindow(owner, service, owner.editorContext());
        window.setAutoRequestFocus(false);
        window.setFocusableWindowState(false);
        window.setLocation(owner.getX() + 260, owner.getY() + 25);
        window.setSize(700, 660);
        window.setVisible(true);
        window.selectTarget(
                new BlockTarget(
                        UUID.randomUUID().toString(),
                        "minecraft:overworld",
                        128,
                        64,
                        -32,
                        BlockTarget.Face.UNSIDED));
        window.addWindowListener(
                new WindowAdapter() {
                    @Override
                    public void windowClosed(WindowEvent event) {
                        service.close();
                    }
                });
        String resources = System.getProperty("totaldebug.previewResources", "");
        window.getRootPane().putClientProperty("inspectionPreviewReady", resources.isBlank());
        if (!resources.isBlank()) {
            Thread.ofPlatform()
                    .daemon()
                    .start(
                            () -> {
                                try (var renderer = ItemRenderBackend.open(Path.of(resources))) {
                                    var images = new HashMap<String, BufferedImage>();
                                    for (String item :
                                            List.of("furnace", "coal", "raw_iron", "iron_ingot"))
                                        images.put(
                                                "minecraft:" + item,
                                                renderer.render(
                                                        ItemRenderRequest.of(
                                                                "minecraft:item/" + item, 128)));
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                find(window).showImages(images);
                                                window.getRootPane()
                                                        .putClientProperty(
                                                                "inspectionPreviewReady", true);
                                            });
                                } catch (Exception failure) {
                                    failure.printStackTrace();
                                }
                            });
        }
        return window;
    }

    public static BlockInspection capture(BlockTarget target, boolean storage) {
        List<BlockInspection.Slot> slots =
                storage
                        ? List.of()
                        : List.of(
                                new BlockInspection.Slot(
                                        0, "minecraft:raw_iron", "Raw Iron", 16, 64),
                                new BlockInspection.Slot(1, "minecraft:coal", "Coal", 8, 64),
                                new BlockInspection.Slot(
                                        2, "minecraft:iron_ingot", "Iron Ingot", 32, 64));
        return new BlockInspection(
                target,
                storage ? "Energy cell" : "Furnace",
                storage ? "example:energy_cell" : "minecraft:furnace",
                storage ? "Example mod" : "Minecraft",
                true,
                1_700_000_000_000L,
                24000,
                Map.of("facing", "north", "lit", "true"),
                List.of(
                        new BlockInspection.CodeLink(
                                "Block", "net.minecraft.world.level.block.FurnaceBlock"),
                        new BlockInspection.CodeLink(
                                "Block entity",
                                "net.minecraft.world.level.block.entity.FurnaceBlockEntity")),
                storage ? -1 : 3,
                slots,
                storage
                        ? List.of(new BlockInspection.Tank("minecraft:water", "Water", 3200, 8000))
                        : List.of(),
                storage ? new BlockInspection.Energy(42000, 80000, true, true) : null,
                List.of());
    }

    private static BlockInspectionPanel find(Container parent) {
        for (Component child : parent.getComponents()) {
            if (child instanceof BlockInspectionPanel panel) return panel;
            if (child instanceof Container nested) {
                var panel = find(nested);
                if (panel != null) return panel;
            }
        }
        return null;
    }
}
