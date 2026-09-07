package com.github.minecraft_ta.totalDebugCompanion.model;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.behavior.BehaviorDocument;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationViewState;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.editors.BehaviorPanel;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.global.BottomInformationBar;

import javax.swing.Icon;
import java.awt.Component;
import java.nio.file.Path;

public final class BehaviorView implements IEditorPanel {
    private final Path path;
    private final BehaviorDocument document;
    private BehaviorPanel panel;

    public BehaviorView(Path path, BehaviorDocument document) {
        this.path = path.toAbsolutePath().normalize();
        this.document = document;
    }

    public Path getPath() { return this.path; }
    public BehaviorDocument getDocument() { return this.document; }
    @Override public String getTitle() { return this.path.getFileName().toString(); }
    @Override public String getTooltip() { return this.document.kind() + " behavior " + this.document.id(); }
    @Override public Icon getIcon() { return Icons.JAVA_FILE; }
    @Override public Component getComponent() {
        if (this.panel == null) this.panel = new BehaviorPanel(this);
        return this.panel;
    }
    @Override public EditorLocation getLocation() {
        return new EditorLocation("Scripts", java.util.List.of(getTitle()), this.path.toString());
    }
    @Override public BottomInformationBar getInformationBar() {
        return this.panel == null ? null : this.panel.getBottomInformationBar();
    }
    @Override public NavigationTarget getNavigationTarget() { return new NavigationTarget.LocalFile(this.path); }
    @Override public JavaEditorContext getJavaEditorContext() { return (BehaviorPanel) getComponent(); }
    @Override public NavigationViewState captureNavigationViewState() {
        return this.panel == null ? NavigationViewState.EMPTY : this.panel.captureNavigationViewState();
    }
    @Override public void restoreNavigationViewState(NavigationViewState state) {
        ((BehaviorPanel) getComponent()).restoreNavigationViewState(state);
    }
    public void navigateToOffset(int offset) { ((BehaviorPanel) getComponent()).navigateToOffset(offset); }
    @Override public boolean canClose() { return this.panel == null || this.panel.canClose(); }
    @Override public void dispose() { if (this.panel != null) this.panel.dispose(); }
}
