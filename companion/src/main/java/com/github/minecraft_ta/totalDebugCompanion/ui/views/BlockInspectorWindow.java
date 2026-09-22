package com.github.minecraft_ta.totalDebugCompanion.ui.views;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionPreviews;
import com.github.minecraft_ta.totalDebugCompanion.inspection.WorldInspectionService;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.FlatIconButton;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection.BlockInspectionPanel;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.CompanionTheme;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.DynamicMatteBorder;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeManager;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionAppearance;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javax.swing.*;

/** A single selected block, with opt-in polling and a retained last capture on disconnect. */
public final class BlockInspectorWindow extends JDialog {
    private final WorldInspectionService service;
    private final EditorContext context;
    private final InspectionPreviews previews = new InspectionPreviews();
    private final BlockInspectionPanel panel;
    private final JLabel status = new JLabel(" ");
    private final JButton refresh = new FlatIconButton(Icons.REFRESH, false);
    private final JCheckBox live = new JCheckBox("Live");
    private final JComboBox<BlockTarget.Face> faces = new JComboBox<>(BlockTarget.Face.values());
    private final Timer timer =
            new Timer(
                    2000,
                    event -> {
                        if (isVisible()
                                && this.connected
                                && (live.isSelected() || this.preparingPreviews)) refresh();
                    });
    private final Consumer<CompanionTheme> themeListener =
            theme -> {
                setIconImages(Icons.createWindowIconImages(theme));
                refresh.setIcon(Icons.REFRESH);
                showLast();
            };
    private BlockTarget target;
    private InspectionResult last;
    private InspectionAppearance lastAppearance;
    private CompletableFuture<InspectionResult> pending;
    private long revision;
    private boolean adjusting, connected = true, disposed, preparingPreviews;

    public BlockInspectorWindow(
            Frame owner, WorldInspectionService service, EditorContext context) {
        super(owner, "Block Inspector", false);
        this.service = service;
        this.context = context;
        panel =
                new BlockInspectionPanel(
                        name ->
                                context.navigation()
                                        .navigate(new NavigationTarget.RuntimeClass(name)));
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setMinimumSize(new Dimension(560, 420));
        setSize(700, 740);
        setIconImages(Icons.createWindowIconImages(ThemeManager.current()));
        JPanel toolbar = new JPanel(new BorderLayout(12, 0));
        toolbar.setBorder(
                BorderFactory.createCompoundBorder(
                        DynamicMatteBorder.separatorRule(0, 0, 1, 0),
                        BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        JPanel access = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        access.add(new JLabel("Face"));
        access.add(faces);
        faces.setRenderer(
                new DefaultListCellRenderer() {
                    @Override
                    public Component getListCellRendererComponent(
                            JList<?> list,
                            Object value,
                            int index,
                            boolean selected,
                            boolean focus) {
                        return super.getListCellRendererComponent(
                                list,
                                value == null ? "" : label((BlockTarget.Face) value),
                                index,
                                selected,
                                focus);
                    }
                });
        faces.setToolTipText("Capability view from the selected face");
        faces.addActionListener(
                event -> {
                    if (!adjusting && target != null) {
                        selectTarget(target.withFace((BlockTarget.Face) faces.getSelectedItem()));
                    }
                });
        refresh.setToolTipText("Refresh inspection (F5)");
        refresh.getAccessibleContext().setAccessibleName("Refresh inspection");
        refresh.addActionListener(event -> refresh());
        live.setToolTipText("Refresh every two seconds while this window is visible");
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(live);
        actions.add(refresh);
        toolbar.add(access, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        add(toolbar, BorderLayout.NORTH);
        add(panel, BorderLayout.CENTER);
        status.setBorder(
                BorderFactory.createCompoundBorder(
                        DynamicMatteBorder.separatorRule(1, 0, 0, 0),
                        BorderFactory.createEmptyBorder(7, 12, 7, 12)));
        status.putClientProperty("html.disable", true);
        add(status, BorderLayout.SOUTH);
        getRootPane()
                .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("F5"), "refreshInspection");
        getRootPane()
                .getActionMap()
                .put(
                        "refreshInspection",
                        new AbstractAction() {
                            @Override
                            public void actionPerformed(ActionEvent event) {
                                refresh();
                            }
                        });
        addWindowListener(
                new WindowAdapter() {
                    @Override
                    public void windowClosing(WindowEvent event) {
                        live.setSelected(false);
                    }
                });
        ThemeManager.addThemeChangeListener(themeListener);
        timer.start();
    }

    public void inspect(BlockTarget target) {
        selectTarget(target);
        if (!isVisible()) {
            setLocationRelativeTo(getOwner());
            setVisible(true);
        }
        toFront();
    }

    void selectTarget(BlockTarget target) {
        if (!target.equals(this.target)) {
            last = null;
            lastAppearance = null;
            panel.clear();
            revision++;
            if (pending != null) pending.cancel(false);
            pending = null;
        }
        this.target = target;
        connected = true;
        refresh.setEnabled(true);
        adjusting = true;
        faces.setSelectedItem(target.face());
        adjusting = false;
        refresh();
    }

    private void refresh() {
        if (disposed || !connected || target == null || pending != null && !pending.isDone())
            return;
        timer.restart();
        long expected = ++revision;
        status.setIcon(null);
        status.setText("Inspecting…");
        refresh.setEnabled(false);
        pending = service.request(target);
        pending.whenComplete(
                (result, failure) ->
                        SwingUtilities.invokeLater(() -> completed(expected, result, failure)));
    }

    private void completed(long expected, InspectionResult result, Throwable failure) {
        if (disposed || expected != revision) return;
        pending = null;
        refresh.setEnabled(connected);
        if (failure != null || result.capture() == null) {
            live.setSelected(false);
            preparingPreviews = false;
            status.setIcon(Icons.ERROR);
            status.setText(
                    failure != null
                            ? "Inspection unavailable: " + failureText(failure)
                            : result.error());
            status.setToolTipText(status.getText());
            return;
        }
        last = result;
        showLast();
        showCaptureStatus();
        var appearance = result.appearance();
        preparingPreviews =
                appearance != null && appearance.state() == InspectionAppearance.State.PREPARING;
        if (appearance == null
                || appearance.archive().isBlank()
                || appearance.equals(lastAppearance)) return;
        lastAppearance = appearance;
        previews.render(appearance)
                .whenComplete(
                        (images, error) ->
                                SwingUtilities.invokeLater(
                                        () -> {
                                            if (disposed
                                                    || last == null
                                                    || !appearance.equals(lastAppearance)) return;
                                            if (error == null) panel.showImages(images);
                                            else {
                                                status.setIcon(Icons.INFORMATION);
                                                status.setText(
                                                        "Item previews unavailable: "
                                                                + failureText(error));
                                                status.setToolTipText(status.getText());
                                            }
                                        }));
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
        refresh.setEnabled(connected);
        if (!connected) {
            revision++;
            if (pending != null) pending.cancel(false);
            pending = null;
            preparingPreviews = false;
            status.setIcon(Icons.INFORMATION);
            status.setText("Disconnected · showing the last capture");
        }
    }

    public void showLast() {
        if (last == null) return;
        panel.showCapture(last.capture(), context.project().runtime() != null);
    }

    private void showCaptureStatus() {
        String time =
                DateTimeFormatter.ofPattern("HH:mm:ss")
                        .withZone(ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(last.capture().capturedAt()));
        status.setIcon(null);
        status.setText(
                (connected ? "" : "Disconnected · ")
                        + (last.capture().authoritative() ? "Server" : "Client copy")
                        + " · captured "
                        + time);
        var appearance = last.appearance();
        if (appearance != null && appearance.state() == InspectionAppearance.State.FAILED) {
            status.setIcon(Icons.INFORMATION);
            status.setText("Item previews unavailable: " + appearance.detail());
        }
        status.setToolTipText(status.getText());
    }

    @Override
    public void dispose() {
        if (!disposed) {
            disposed = true;
            revision++;
            timer.stop();
            if (pending != null) pending.cancel(false);
            ThemeManager.removeThemeChangeListener(themeListener);
            previews.close();
        }
        super.dispose();
    }

    private static String label(BlockTarget.Face face) {
        if (face == BlockTarget.Face.UNSIDED) return "Default";
        String name = face.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String failureText(Throwable failure) {
        while (failure.getCause() != null) failure = failure.getCause();
        return failure.getMessage() == null
                ? failure.getClass().getSimpleName()
                : failure.getMessage();
    }
}
