package com.github.minecraft_ta.totalDebugCompanion.model;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.inspection.SubjectLabels;
import com.github.minecraft_ta.totalDebugCompanion.inspection.WorldInspectionService;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection.ComparisonPanel;
import com.github.minecraft_ta.totalDebugCompanion.util.UIUtils;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import javax.swing.Icon;
import java.awt.Component;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Compares two subjects live: both are inspected again and only their differences are listed. */
public final class InspectionCompareView implements IEditorPanel {
    private final EditorContext context;
    private final SubjectRef left;
    private final SubjectRef right;
    private final ComparisonPanel panel;
    private long requestSerial;
    private boolean disposed;

    public InspectionCompareView(EditorContext context, SubjectRef left, SubjectRef right) {
        this.context = Objects.requireNonNull(context, "context");
        this.left = Objects.requireNonNull(left, "left");
        this.right = Objects.requireNonNull(right, "right");
        this.panel = new ComparisonPanel(this::refresh);
        refresh();
    }

    public SubjectRef left() {
        return this.left;
    }

    public SubjectRef right() {
        return this.right;
    }

    public void refresh() {
        WorldInspectionService service = this.context.inspections();
        if (this.disposed) return;
        if (service == null || !service.isConnected()) {
            this.panel.showStatus(Icons.INFORMATION, "Minecraft is not connected. Connect the game to compare.");
            return;
        }
        long serial = ++this.requestSerial;
        this.panel.showLoading();
        CompletableFuture<InspectionResult> leftResult = service.request(this.left, 0);
        CompletableFuture<InspectionResult> rightResult = service.request(this.right, 0);
        leftResult.thenCombine(rightResult, (first, second) -> new InspectionResult[]{first, second})
                .whenComplete((results, failure) -> UIUtils.onEdt(() -> {
                    if (this.disposed || serial != this.requestSerial) return;
                    if (failure != null) {
                        Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause() : failure;
                        this.panel.showStatus(Icons.ERROR, cause.getMessage() == null
                                ? cause.getClass().getSimpleName() : cause.getMessage());
                        return;
                    }
                    for (InspectionResult result : results) {
                        if (result.status() != InspectionResult.Status.OK) {
                            this.panel.showStatus(Icons.WARNING, result.message());
                            return;
                        }
                    }
                    InspectionDiff.Result diff = InspectionDiff.compare(results[0].inspection(),
                            results[1].inspection(), InspectionDiff.Options.COMPARE);
                    this.panel.showComparison(results[0].inspection(), results[1].inspection(), diff);
                }));
    }

    @Override
    public String getTitle() {
        return "Compare " + SubjectLabels.shortLabel(this.left) + " and " + SubjectLabels.shortLabel(this.right);
    }

    @Override
    public String getTooltip() {
        return this.left.format() + "\n" + this.right.format();
    }

    @Override
    public Icon getIcon() {
        return Icons.COMPARE;
    }

    @Override
    public Component getComponent() {
        return this.panel;
    }

    @Override
    public NavigationTarget getNavigationTarget() {
        return new NavigationTarget.WorldComparison(this.left, this.right);
    }

    @Override
    public void dispose() {
        this.disposed = true;
    }
}
