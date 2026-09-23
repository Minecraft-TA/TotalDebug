package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.PopupElements;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.FlatIconButton;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.values.ScriptResultTree;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeColors;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The Swing surface of one inspection tab. It renders what its controller gives it and forwards commands. */
public final class InspectionPanel extends JPanel {
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** Commands issued from the panel. */
    public interface Controller extends InspectionTree.Actions {
        void refresh();

        void toggleBaseline();

        void compare(Component anchor);

        void copyReference();

        void loadRaw();
    }

    private final Controller controller;
    private final JLabel title = new JLabel();
    private final JLabel subtitle = PopupElements.label("");
    private final JLabel capture = PopupElements.label("");
    private final JLabel baseline = PopupElements.label("");
    private final JPanel notices = PopupElements.column();
    private final JLabel status = PopupElements.label("");
    private final JButton retry;
    private final JButton refresh;
    private final JButton baselineButton;
    private final JButton compare;
    private final JButton openClass;
    private final JButton copyReference;
    private final InspectionTree tree;
    private final JPanel rawPanel = new JPanel(new BorderLayout());
    private final JButton rawToggle;
    private final ScriptResultTree rawTree = new ScriptResultTree();
    private final JScrollPane rawScroll = new JScrollPane(this.rawTree);
    private List<Link> code = List.of();
    private boolean live = true;
    private boolean runtimeReady;
    private boolean hasInspection;

    public InspectionPanel(Controller controller) {
        super(new BorderLayout());
        this.controller = Objects.requireNonNull(controller, "controller");
        this.tree = new InspectionTree(controller);
        this.title.putClientProperty("html.disable", true);
        this.title.setFont(this.title.getFont().deriveFont(Font.BOLD, this.title.getFont().getSize2D() + 2f));
        this.refresh = PopupElements.icon(Icons.REFRESH, "Refresh (F5)", controller::refresh);
        this.baselineButton = new FlatIconButton(Icons.ADD_TO_WATCH, true);
        this.baselineButton.setToolTipText("Capture baseline");
        this.baselineButton.getAccessibleContext().setAccessibleName("Capture baseline");
        this.baselineButton.addActionListener(event -> controller.toggleBaseline());
        this.compare = PopupElements.icon(Icons.COMPARE, "Compare with…", () -> controller.compare(this.compareAnchor()));
        this.openClass = PopupElements.icon(Icons.JUMP_TO_SOURCE, "Open class", this::openClassMenu);
        this.copyReference = PopupElements.icon(Icons.COPY, "Copy reference", controller::copyReference);
        this.retry = PopupElements.link("Retry", Icons.REFRESH, controller::refresh);
        this.rawToggle = PopupElements.link("Raw fields", Icons.RIGHT_ARROW, this::toggleRaw);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        toolbar.setOpaque(false);
        for (JButton button : List.of(this.refresh, this.baselineButton, this.compare, this.openClass, this.copyReference)) {
            toolbar.add(button);
        }
        JPanel header = PopupElements.column();
        header.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        header.add(PopupElements.row(this.title, toolbar));
        header.add(Box.createVerticalStrut(2));
        header.add(this.subtitle);
        header.add(Box.createVerticalStrut(4));
        header.add(this.capture);
        header.add(this.baseline);
        header.add(this.notices);
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        statusRow.setOpaque(false);
        statusRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusRow.add(this.status);
        statusRow.add(Box.createHorizontalStrut(8));
        statusRow.add(this.retry);
        header.add(statusRow);
        for (JLabel label : List.of(this.subtitle, this.capture, this.baseline, this.status)) {
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        this.subtitle.setForeground(ThemeColors.secondaryText());

        JScrollPane treeScroll = new JScrollPane(this.tree);
        treeScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeColors.separator()));
        this.rawScroll.setPreferredSize(new Dimension(200, 240));
        this.rawScroll.setBorder(BorderFactory.createEmptyBorder());
        this.rawScroll.setVisible(false);
        JPanel rawHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        rawHeader.add(this.rawToggle);
        this.rawPanel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeColors.separator()));
        this.rawPanel.add(rawHeader, BorderLayout.NORTH);
        this.rawPanel.add(this.rawScroll, BorderLayout.CENTER);

        add(header, BorderLayout.NORTH);
        add(treeScroll, BorderLayout.CENTER);
        add(this.rawPanel, BorderLayout.SOUTH);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("F5"), "refreshInspection");
        getActionMap().put("refreshInspection", ContextMenus.action("Refresh", Icons.REFRESH, "F5", controller::refresh));
        showStatus(null, "");
        refreshButtons();
    }

    public InspectionTree tree() {
        return this.tree;
    }

    public void showHeader(String title, String subtitle) {
        this.title.setText(title);
        this.subtitle.setText(subtitle);
        this.subtitle.setVisible(!subtitle.isEmpty());
    }

    public void showLoading() {
        showStatus(Icons.REFRESH, "Inspecting…");
        this.retry.setVisible(false);
    }

    /** Shows why the latest request produced no inspection; the previous one, if any, stays visible. */
    public void showStatus(Icon icon, String message) {
        this.status.setIcon(icon);
        this.status.setText(message);
        this.status.setVisible(!message.isEmpty());
        this.retry.setVisible(!message.isEmpty() && icon == Icons.ERROR);
    }

    public void showInspection(Inspection inspection, Map<String, InspectionDiff.Entry> changes, String baselineSummary,
                               String focus) {
        this.hasInspection = true;
        showHeader(inspection.identity().title(), subtitle(inspection));
        this.capture.setText(captureText(inspection.capture(), this.live));
        this.capture.setIcon(inspection.capture().authority() == Capture.Authority.CLIENT_COPY ? Icons.WARNING : null);
        this.capture.setToolTipText(inspection.capture().authority() == Capture.Authority.CLIENT_COPY
                ? "Built from what the client has been sent; it may be incomplete or stale."
                : null);
        this.baseline.setText(baselineSummary);
        this.baseline.setVisible(!baselineSummary.isEmpty());
        this.notices.removeAll();
        for (Notice notice : inspection.notices()) {
            JLabel label = PopupElements.label(notice.text());
            label.setIcon(notice.severity() == Notice.Severity.WARNING ? Icons.WARNING : Icons.INFORMATION);
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            this.notices.add(label);
        }
        this.code = inspection.identity().code();
        showStatus(null, "");
        this.tree.show(inspection, changes, focus);
        if (inspection.raw() != null) {
            this.rawTree.showResult(inspection.raw());
        }
        refreshButtons();
        revalidate();
        repaint();
    }

    public void setBaselineActive(boolean active) {
        this.baselineButton.setSelected(active);
        String name = active ? "Clear baseline" : "Capture baseline";
        this.baselineButton.setToolTipText(name);
        this.baselineButton.getAccessibleContext().setAccessibleName(name);
    }

    public void setLive(boolean live, Capture capture) {
        this.live = live;
        if (capture != null) {
            this.capture.setText(captureText(capture, live));
        }
        refreshButtons();
    }

    public void setRuntimeReady(boolean ready) {
        this.runtimeReady = ready;
        refreshButtons();
    }

    public void setRaw(ExecutionValue raw) {
        if (raw == null) {
            this.rawTree.clearResult();
        } else {
            this.rawTree.showResult(raw);
        }
    }

    public boolean rawVisible() {
        return this.rawScroll.isVisible();
    }

    private void toggleRaw() {
        boolean visible = !this.rawScroll.isVisible();
        this.rawScroll.setVisible(visible);
        this.rawToggle.setIcon(visible ? Icons.DOWN_ARROW : Icons.RIGHT_ARROW);
        if (visible) {
            this.controller.loadRaw();
        }
        revalidate();
        repaint();
    }

    private void refreshButtons() {
        this.refresh.setEnabled(this.live);
        this.refresh.setToolTipText(this.live ? "Refresh (F5)" : "Minecraft is not connected");
        this.baselineButton.setEnabled(this.hasInspection);
        this.compare.setEnabled(this.hasInspection);
        this.openClass.setEnabled(!this.code.isEmpty() && this.runtimeReady);
        this.openClass.setToolTipText(this.code.isEmpty() ? "No class is known for this subject"
                : this.runtimeReady ? "Open class" : "The class index is not ready");
        this.rawToggle.setEnabled(this.live || this.hasInspection);
    }

    private void openClassMenu() {
        if (this.code.size() == 1) {
            this.controller.openCode(this.code.getFirst().code());
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        for (Link link : this.code) {
            CodeRef target = link.code();
            menu.add(new JMenuItem(ContextMenus.action(link.label() + ": " + InspectionTree.simpleName(target),
                    Icons.JAVA_CLASS, null, () -> this.controller.openCode(target))));
        }
        menu.show(this.openClass, 0, this.openClass.getHeight());
    }

    private Component compareAnchor() {
        return this.compare;
    }

    static String subtitle(Inspection inspection) {
        String type = inspection.identity().typeId();
        String location = inspection.identity().location();
        if (type.isEmpty()) return location;
        if (location.isEmpty()) return type;
        return type + " · " + location;
    }

    public static String time(long wallTimeMillis) {
        return TIME.format(Instant.ofEpochMilli(wallTimeMillis));
    }

    static String captureText(Capture capture, boolean live) {
        String side = capture.authority() == Capture.Authority.CLIENT_COPY
                ? "Client copy"
                : capture.side() == Capture.Side.SERVER ? "Server" : "Client";
        String text = side + " · tick " + capture.gameTime() + " · " + TIME.format(Instant.ofEpochMilli(capture.wallTimeMillis()));
        return live ? text : text + " · not live";
    }
}
