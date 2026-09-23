package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.ui.PopupElements;
import com.github.minecraft_ta.totalDebugCompanion.ui.UiMetrics;
import com.github.minecraft_ta.totalDebugCompanion.ui.speedsearch.SpeedSearch;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeColors;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Two inspections side by side, showing only the facts that differ unless unchanged facts are requested. */
public final class ComparisonPanel extends JPanel {
    private final JLabel leftCapture = PopupElements.label("");
    private final JLabel rightCapture = PopupElements.label("");
    private final JLabel stacking = PopupElements.label("");
    private final JLabel status = PopupElements.label("");
    private final JLabel onlyOneSide = PopupElements.label("");
    private final JCheckBox showUnchanged = new JCheckBox("Show unchanged");
    private final Model model = new Model();
    private final JTable table = new JTable(this.model);
    private InspectionDiff.Result result;

    public ComparisonPanel(Runnable refresh) {
        super(new BorderLayout());
        Objects.requireNonNull(refresh, "refresh");
        JButton refreshButton = PopupElements.icon(Icons.REFRESH, "Refresh both", refresh);
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        toolbar.setOpaque(false);
        toolbar.add(this.showUnchanged);
        toolbar.add(refreshButton);
        this.showUnchanged.addActionListener(event -> rebuild());

        JPanel header = PopupElements.column();
        header.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        header.add(PopupElements.row(this.leftCapture, toolbar));
        header.add(Box.createVerticalStrut(4));
        for (JLabel label : List.of(this.rightCapture, this.stacking, this.onlyOneSide, this.status)) {
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            header.add(label);
        }
        this.leftCapture.setForeground(ThemeColors.secondaryText());
        this.rightCapture.setForeground(ThemeColors.secondaryText());

        this.table.setRowHeight(UiMetrics.TREE_ROW_HEIGHT);
        this.table.setFillsViewportHeight(true);
        this.table.setShowHorizontalLines(false);
        this.table.setDefaultRenderer(Object.class, new Renderer());
        SpeedSearch.install(this.table, row -> this.model.rowText(row));
        JScrollPane scroll = new JScrollPane(this.table);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeColors.separator()));
        add(header, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        showStatus(null, "");
    }

    public void showLoading() {
        showStatus(Icons.REFRESH, "Inspecting both subjects…");
    }

    public void showStatus(Icon icon, String message) {
        this.status.setIcon(icon);
        this.status.setText(message);
        this.status.setVisible(!message.isEmpty());
    }

    public void showComparison(Inspection left, Inspection right, InspectionDiff.Result result) {
        this.result = Objects.requireNonNull(result, "result");
        this.leftCapture.setText("Left: " + InspectionPanel.subtitle(left) + " · "
                + InspectionPanel.captureText(left.capture(), true));
        this.rightCapture.setText("Right: " + InspectionPanel.subtitle(right) + " · "
                + InspectionPanel.captureText(right.capture(), true));
        this.stacking.setText(result.stacking() == null ? "" : result.stacking());
        this.stacking.setIcon(result.stacking() == null ? null : Icons.VALUE);
        this.stacking.setToolTipText(result.stacking() == null ? null
                : "Derived from the vanilla merge rule; no merge was attempted.");
        this.stacking.setVisible(result.stacking() != null);
        List<String> sides = new ArrayList<>();
        if (!result.onlyLeft().isEmpty()) sides.add("Only left: " + String.join(", ", result.onlyLeft()));
        if (!result.onlyRight().isEmpty()) sides.add("Only right: " + String.join(", ", result.onlyRight()));
        this.onlyOneSide.setText(String.join(" · ", sides));
        this.onlyOneSide.setVisible(!sides.isEmpty());
        this.model.setColumns(column("Left", left), column("Right", right));
        showStatus(null, result.identical() ? "No differences, apart from location and tick-to-tick values." : "");
        rebuild();
    }

    private static String column(String side, Inspection inspection) {
        String location = inspection.identity().location();
        return side + ": " + inspection.identity().title() + (location.isEmpty() ? "" : " · " + location);
    }

    private void rebuild() {
        if (this.result == null) return;
        List<InspectionDiff.Entry> entries = new ArrayList<>(this.result.entries());
        if (this.showUnchanged.isSelected()) entries.addAll(this.result.unchanged());
        entries.sort((first, second) -> first.group().compareTo(second.group()));
        this.model.setEntries(entries);
    }

    int rowCount() {
        return this.model.getRowCount();
    }

    String cell(int row, int column) {
        return String.valueOf(this.model.getValueAt(row, column));
    }

    private record TableRow(String group, InspectionDiff.Entry entry) {
    }

    private static final class Model extends AbstractTableModel {
        private final List<TableRow> rows = new ArrayList<>();
        private String left = "Left";
        private String right = "Right";

        void setColumns(String left, String right) {
            this.left = left;
            this.right = right;
            fireTableStructureChanged();
        }

        void setEntries(List<InspectionDiff.Entry> entries) {
            this.rows.clear();
            String group = null;
            for (InspectionDiff.Entry entry : entries) {
                if (!entry.group().equals(group)) {
                    group = entry.group();
                    this.rows.add(new TableRow(group, null));
                }
                this.rows.add(new TableRow(group, entry));
            }
            fireTableDataChanged();
        }

        String rowText(int row) {
            TableRow content = this.rows.get(row);
            return content.entry() == null ? content.group() : content.entry().label();
        }

        boolean header(int row) {
            return this.rows.get(row).entry() == null;
        }

        InspectionDiff.Change change(int row) {
            TableRow content = this.rows.get(row);
            return content.entry() == null ? null : content.entry().change();
        }

        @Override public int getRowCount() { return this.rows.size(); }

        @Override public int getColumnCount() { return 3; }

        @Override public String getColumnName(int column) {
            return switch (column) {
                case 0 -> "Fact";
                case 1 -> this.left;
                default -> this.right;
            };
        }

        @Override public Object getValueAt(int row, int column) {
            TableRow content = this.rows.get(row);
            if (content.entry() == null) {
                return column == 0 ? content.group() : "";
            }
            InspectionDiff.Entry entry = content.entry();
            return switch (column) {
                case 0 -> entry.label();
                case 1 -> entry.left() == null ? "—" : entry.left().value();
                default -> entry.right() == null ? "—" : entry.right().value();
            };
        }
    }

    private final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                                                       int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            putClientProperty("html.disable", true);
            boolean header = ComparisonPanel.this.model.header(row);
            setFont(header ? table.getFont().deriveFont(Font.BOLD) : table.getFont());
            setIcon(null);
            if (!selected) {
                setForeground(ComparisonPanel.this.model.change(row) == InspectionDiff.Change.UNCHANGED
                        ? ThemeColors.mutedText() : ThemeColors.text());
            }
            setToolTipText(String.valueOf(value).length() > 60 ? String.valueOf(value) : null);
            return this;
        }
    }
}
