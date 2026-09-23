package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionFixtures;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectionPanelTest {
    @Test
    void theDiagnosisComesFirstWithEvidenceAndRuleUnderItsStatements() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RecordingController controller = new RecordingController();
            InspectionPanel panel = new InspectionPanel(controller);

            panel.showInspection(InspectionFixtures.furnaceBlocked(), Map.of(), "", "");
            InspectionTree tree = panel.tree();

            assertEquals("Waiting for output space", rowText(tree, 0));
            assertEquals("The output holds 64 of 64 Iron Ingot.", rowText(tree, 1));
            TreePath merge = findRow(tree, row -> row instanceof InspectionTree.StatementRow statement
                    && statement.statement().key().equals("merge"));
            tree.expandPath(merge);
            DefaultMutableTreeNode mergeNode = (DefaultMutableTreeNode) merge.getLastPathComponent();
            assertEquals(3, mergeNode.getChildCount(), "two evidence facts and one rule");
            assertTrue(((DefaultMutableTreeNode) mergeNode.getChildAt(2)).getUserObject() instanceof InspectionTree.RuleRow);
            assertTrue(tree.activate(new TreePath(((DefaultMutableTreeNode) mergeNode.getChildAt(2)).getPath())));
            assertEquals("net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity",
                    controller.code.getFirst().binaryName());
        });
    }

    @Test
    void factsFollowTheirLinksAndOfferTheSameMenuEverywhere() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RecordingController controller = new RecordingController();
            InspectionPanel panel = new InspectionPanel(controller);
            panel.showInspection(InspectionFixtures.furnaceBlocked(), Map.of(), "", "");
            InspectionTree tree = panel.tree();

            TreePath output = findRow(tree, row -> row instanceof InspectionTree.FactRow fact
                    && fact.path().equals("total_debug:inventory/slot.2"));
            assertTrue(tree.activate(output));
            assertEquals(new SubjectRef.BlockSlotStack(InspectionFixtures.FURNACE_AT, 2),
                    controller.links.getFirst().subject());

            TreePath extractor = findRow(tree, row -> row instanceof InspectionTree.StatementRow statement
                    && statement.statement().key().equals("extractor.0"));
            JPopupMenu menu = tree.menu(extractor);
            assertEquals("Inspect Hopper", ((JMenuItem) menu.getComponent(0)).getText());
            assertTrue(texts(menu).contains("Copy"));
            assertTrue(texts(menu).contains("Copy reference to Hopper"));
        });
    }

    @Test
    void theFocusedFaceIsSelected() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            InspectionPanel panel = new InspectionPanel(new RecordingController());

            panel.showInspection(InspectionFixtures.furnaceBlocked(), Map.of(), "", "west");

            Object selected = ((DefaultMutableTreeNode) panel.tree().getSelectionPath().getLastPathComponent()).getUserObject();
            assertEquals("total_debug:automation/west", ((InspectionTree.FactRow) selected).path());
        });
    }

    @Test
    void baselineChangesAreMarkedOnTheirFacts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            InspectionPanel panel = new InspectionPanel(new RecordingController());
            Inspection before = InspectionFixtures.hopperBlocked(1200, 0);
            Inspection after = InspectionFixtures.hopperBlocked(1300, 7);
            InspectionDiff.Result diff = InspectionDiff.compare(before, after, InspectionDiff.Options.BEFORE_AFTER);

            panel.showInspection(after, diff.byPath(), "1 change since the baseline at 12:00:00", "");

            TreePath cooldown = findRow(panel.tree(), row -> row instanceof InspectionTree.FactRow fact
                    && fact.path().equals("minecraft:hopper/cooldown"));
            InspectionTree.FactRow row = (InspectionTree.FactRow) ((DefaultMutableTreeNode) cooldown.getLastPathComponent()).getUserObject();
            assertEquals("0 ticks", row.change().left().value());
            assertNotNull(findLabel(panel, "1 change since the baseline at 12:00:00"));
        });
    }

    @Test
    void clientCopiesAreLabeledAndDisconnectionDisablesRefresh() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            InspectionPanel panel = new InspectionPanel(new RecordingController());
            Inspection furnace = InspectionFixtures.furnaceBlocked();
            Capture clientCopy = new Capture(Capture.Side.CLIENT, Capture.Authority.CLIENT_COPY, "minecraft:overworld",
                    5, furnace.capture().wallTimeMillis(), 10);
            Inspection copy = new Inspection(furnace.subject(), furnace.identity(), clientCopy, null,
                    furnace.aspects(), furnace.notices(), null);

            panel.showInspection(copy, Map.of(), "", "");
            assertNotNull(findLabelStartingWith(panel, "Client copy · tick 5"));

            panel.setLive(false, clientCopy);
            assertTrue(findLabelStartingWith(panel, "Client copy · tick 5").getText().endsWith("not live"));
            assertFalse(button(panel, "Minecraft is not connected").isEnabled());
            assertFalse(button(panel, "The class index is not ready").isEnabled());
            panel.setRuntimeReady(true);
            assertTrue(button(panel, "Open class").isEnabled());
        });
    }

    @Test
    void comparisonsListDifferencesAndCanShowUnchangedFacts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ComparisonPanel panel = new ComparisonPanel(() -> { });
            Inspection left = InspectionFixtures.hopperBlocked(1200, 0);
            Inspection right = InspectionFixtures.hopperWorking();
            InspectionDiff.Result diff = InspectionDiff.compare(left, right, InspectionDiff.Options.COMPARE);

            panel.showComparison(left, right, diff);
            int differing = panel.rowCount();
            List<String> labels = new ArrayList<>();
            for (int row = 0; row < differing; row++) labels.add(panel.cell(row, 0));

            assertTrue(labels.contains("Facing"));
            assertFalse(labels.contains("Pull"));
            assertFalse(labels.contains("Position"));
            JCheckBox unchanged = find(panel, JCheckBox.class);
            unchanged.doClick();
            assertTrue(panel.rowCount() > differing);
        });
    }

    private static String rowText(InspectionTree tree, int row) {
        Object value = ((DefaultMutableTreeNode) tree.getPathForRow(row).getLastPathComponent()).getUserObject();
        return ((InspectionTree.Row) value).text();
    }

    private static TreePath findRow(InspectionTree tree, Predicate<InspectionTree.Row> matches) {
        for (int row = 0; row < tree.getRowCount(); row++) {
            TreePath path = tree.getPathForRow(row);
            Object value = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
            if (value instanceof InspectionTree.Row content && matches.test(content)) return path;
        }
        throw new AssertionError("No matching row");
    }

    private static List<String> texts(JPopupMenu menu) {
        List<String> texts = new ArrayList<>();
        for (Component component : menu.getComponents()) {
            if (component instanceof JMenuItem item) texts.add(item.getText());
        }
        return texts;
    }

    private static JLabel findLabel(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JLabel label && text.equals(label.getText())) return label;
            if (component instanceof Container child) {
                JLabel found = findLabel(child, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static JLabel findLabelStartingWith(Container root, String prefix) {
        for (Component component : root.getComponents()) {
            if (component instanceof JLabel label && label.getText() != null && label.getText().startsWith(prefix)) {
                return label;
            }
            if (component instanceof Container child) {
                JLabel found = findLabelStartingWith(child, prefix);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static AbstractButton button(Container root, String tooltip) {
        AbstractButton found = findButton(root, tooltip);
        if (found == null) throw new AssertionError("No button with tooltip " + tooltip);
        return found;
    }

    private static AbstractButton findButton(Container root, String tooltip) {
        for (Component component : root.getComponents()) {
            if (component instanceof AbstractButton button && tooltip.equals(button.getToolTipText())) return button;
            if (component instanceof Container child) {
                AbstractButton found = findButton(child, tooltip);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends Component> T find(Container root, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) return type.cast(component);
            if (component instanceof Container child) {
                T found = find(child, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static final class RecordingController implements InspectionPanel.Controller {
        private final List<Link> links = new ArrayList<>();
        private final List<CodeRef> code = new ArrayList<>();

        @Override public void refresh() { }
        @Override public void toggleBaseline() { }
        @Override public void compare(Component anchor) { }
        @Override public void copyReference() { }
        @Override public void loadRaw() { }
        @Override public void open(Link link) { this.links.add(link); }
        @Override public void openCode(CodeRef code) { this.code.add(code); }
    }
}
