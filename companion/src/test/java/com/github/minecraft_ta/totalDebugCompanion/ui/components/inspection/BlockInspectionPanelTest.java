package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import static org.junit.jupiter.api.Assertions.*;

import com.github.minecraft_ta.totalDebugCompanion.ui.views.BlockInspectorPreview;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;

import org.junit.jupiter.api.Test;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.swing.JButton;
import javax.swing.SwingUtilities;

class BlockInspectionPanelTest {
    @Test
    void classLinksNavigateAndWaitForTheRuntimeIndex() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    var navigations = new ArrayList<String>();
                    var panel = new BlockInspectionPanel(navigations::add);
                    var target =
                            new BlockTarget(
                                    UUID.randomUUID().toString(),
                                    "minecraft:overworld",
                                    0,
                                    64,
                                    0,
                                    BlockTarget.Face.UNSIDED);
                    var capture = BlockInspectorPreview.capture(target, false);
                    panel.showCapture(capture, false);
                    assertFalse(link(panel).isEnabled());
                    panel.showCapture(capture, true);
                    assertTrue(link(panel).isEnabled());
                    link(panel).doClick();
                    assertEquals(
                            List.of("net.minecraft.world.level.block.FurnaceBlock"), navigations);
                });
    }

    private static JButton link(Container parent) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton button
                    && button.getText() != null
                    && button.getText().contains("FurnaceBlock")
                    && !button.getText().contains("Entity")) return button;
            if (child instanceof Container nested) {
                var found = link(nested);
                if (found != null) return found;
            }
        }
        return null;
    }
}
