package com.github.minecraft_ta.totalDebugCompanion.model;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.inspection.SubjectLabels;
import com.github.minecraft_ta.totalDebugCompanion.inspection.WorldInspectionService;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTargets;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationViewState;
import com.github.minecraft_ta.totalDebugCompanion.project.ProjectScope;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection.InspectionPanel;
import com.github.minecraft_ta.totalDebugCompanion.util.UIUtils;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.scnet.InspectRequestMessage;
import javax.swing.Icon;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletionException;

/**
 * An editor tab that inspects one subject in the connected game. It keeps its last inspection when Minecraft
 * disconnects, can hold a baseline to show what changed, and follows links to related subjects and code.
 */
public final class InspectionView implements IEditorPanel, InspectionPanel.Controller {
    private final EditorContext context;
    private final SubjectRef subject;
    private final InspectionPanel panel;
    private String focus;
    private Inspection current;
    private Inspection baseline;
    private long requestSerial;
    private boolean rawRequested;
    private boolean disposed;

    public InspectionView(EditorContext context, SubjectRef subject, String focus) {
        this.context = Objects.requireNonNull(context, "context");
        this.subject = Objects.requireNonNull(subject, "subject");
        this.focus = Objects.requireNonNullElse(focus, "");
        this.panel = new InspectionPanel(this);
        this.panel.showHeader(SubjectLabels.shortLabel(subject), subject.format());
        WorldInspectionService service = context.inspections();
        if (service != null) {
            this.baseline = service.snapshots().baseline(subject);
        }
        this.panel.setBaselineActive(this.baseline != null);
        this.panel.setRuntimeReady(runtimeReady());
        refresh();
    }

    public SubjectRef subject() {
        return this.subject;
    }

    /** The latest inspection, or null before the first one arrives. */
    public Inspection inspection() {
        return this.current;
    }

    /** Selects the part a player pointed at. An already loaded view refreshes, since navigating asks for now. */
    public void reveal(String focus) {
        String requested = Objects.requireNonNullElse(focus, "");
        if (!requested.isEmpty()) {
            this.focus = requested;
            this.panel.tree().focus(requested);
        }
        if (this.current != null) {
            refresh();
        }
    }

    public void connectionChanged(boolean connected) {
        this.panel.setLive(connected, this.current == null ? null : this.current.capture());
        this.panel.setRuntimeReady(runtimeReady());
    }

    @Override
    public void refresh() {
        WorldInspectionService service = this.context.inspections();
        if (this.disposed) {
            return;
        }
        if (service == null || !service.isConnected()) {
            this.panel.setLive(false, this.current == null ? null : this.current.capture());
            // A shown inspection is already marked "not live" in its capture line.
            this.panel.showStatus(this.current == null ? Icons.INFORMATION : null, this.current == null
                    ? "Minecraft is not connected. Connect the game to inspect this subject." : "");
            return;
        }
        this.panel.setLive(true, this.current == null ? null : this.current.capture());
        long serial = ++this.requestSerial;
        this.panel.showLoading();
        int flags = this.rawRequested ? InspectRequestMessage.INCLUDE_RAW : 0;
        service.request(this.subject, flags).whenComplete((result, failure) -> UIUtils.onEdt(() -> {
            if (this.disposed || serial != this.requestSerial) {
                return;
            }
            if (failure != null) {
                Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                        ? failure.getCause()
                        : failure;
                this.panel.showStatus(Icons.ERROR, message(cause));
                return;
            }
            accept(result);
        }));
    }

    void accept(InspectionResult result) {
        if (result.status() != InspectionResult.Status.OK) {
            Icon icon = result.status() == InspectionResult.Status.FAILED ? Icons.ERROR : Icons.WARNING;
            String prefix = switch (result.status()) {
                case DENIED -> "Inspection refused: ";
                case UNAVAILABLE -> "Unavailable: ";
                case BUSY -> "Busy: ";
                default -> "";
            };
            this.panel.showStatus(icon, prefix + result.message());
            return;
        }
        this.current = result.inspection();
        render();
        this.context.navigation().refreshEditorTitles();
    }

    private void render() {
        Map<String, InspectionDiff.Entry> changes = Map.of();
        String baselineSummary = "";
        if (this.baseline != null && this.current != null) {
            InspectionDiff.Result diff = InspectionDiff.compare(this.baseline, this.current,
                    InspectionDiff.Options.BEFORE_AFTER);
            changes = diff.byPath();
            int count = diff.entries().size();
            baselineSummary = (count == 0 ? "No changes" : count == 1 ? "1 change" : count + " changes")
                    + " since the baseline at "
                    + InspectionPanel.time(this.baseline.capture().wallTimeMillis());
        }
        this.panel.showInspection(this.current, changes, baselineSummary, this.focus);
        this.panel.setRuntimeReady(runtimeReady());
    }

    @Override
    public void toggleBaseline() {
        WorldInspectionService service = this.context.inspections();
        if (this.baseline != null) {
            if (service != null) service.snapshots().clear(this.baseline);
            this.baseline = null;
        } else if (this.current != null) {
            this.baseline = this.current;
            if (service != null) service.snapshots().capture(this.current);
        }
        this.panel.setBaselineActive(this.baseline != null);
        if (this.current != null) render();
    }

    @Override
    public void compare(Component anchor) {
        List<InspectionView> others = new ArrayList<>();
        for (IEditorPanel editor : this.context.navigation().openEditors()) {
            if (editor instanceof InspectionView view && view != this && view.inspection() != null
                    && view.subject().kind() == this.subject.kind()) {
                others.add(view);
            }
        }
        JPopupMenu menu = new JPopupMenu();
        if (others.isEmpty()) {
            JMenuItem empty = new JMenuItem("Open another inspection of the same kind to compare");
            empty.setEnabled(false);
            menu.add(empty);
        }
        for (InspectionView other : others) {
            String label = other.inspection().identity().title() + " · " + other.inspection().identity().location();
            menu.add(new JMenuItem(ContextMenus.action(label, Icons.INSPECT, null, () -> this.context.navigation()
                    .navigate(new NavigationTarget.WorldComparison(this.subject, other.subject())))));
        }
        menu.show(anchor, 0, anchor.getHeight());
    }

    @Override
    public void copyReference() {
        ContextMenus.copyText(this.subject.format());
    }

    @Override
    public void loadRaw() {
        if (this.rawRequested && this.current != null && this.current.raw() != null) {
            return;
        }
        this.rawRequested = true;
        refresh();
    }

    @Override
    public void open(Link link) {
        if (link.subject() != null) {
            this.context.navigation().navigate(new NavigationTarget.WorldSubject(link.subject()));
        } else {
            openCode(link.code());
        }
    }

    @Override
    public void openCode(CodeRef code) {
        if (code == null) return;
        this.context.navigation().navigate(NavigationTargets.fromClassOpen(code.binaryName(), code.targetKind(),
                code.identifier()));
    }

    private boolean runtimeReady() {
        ProjectScope project = this.context.project();
        return project != null && project.runtime() != null;
    }

    private static String message(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    @Override
    public String getTitle() {
        return this.current == null ? SubjectLabels.shortLabel(this.subject) : this.current.identity().title();
    }

    @Override
    public String getTooltip() {
        return this.subject.format();
    }

    @Override
    public Icon getIcon() {
        return Icons.INSPECT;
    }

    @Override
    public Component getComponent() {
        return this.panel;
    }

    @Override
    public NavigationTarget getNavigationTarget() {
        return new NavigationTarget.WorldSubject(this.subject);
    }

    @Override
    public NavigationViewState captureNavigationViewState() {
        return NavigationViewState.EMPTY;
    }

    @Override
    public void dispose() {
        this.disposed = true;
    }
}
