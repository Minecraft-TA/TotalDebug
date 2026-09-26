package com.github.minecraft_ta.totalDebugCompanion.model;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.catalog.ResourcePacksPanel;

import javax.swing.Icon;
import java.awt.Component;

/** A tab listing the pack's resource packs and their files. */
public final class ResourcePacksView implements IEditorPanel {
    private final ResourcePacksPanel panel;

    public ResourcePacksView(EditorContext context) {
        this.panel = new ResourcePacksPanel(context.project().profile().workspaceDirectory(), context.project().catalog(),
                context.project().resources(), context.navigation()::navigate);
    }

    /** Reads the packs again. */
    public void refresh() {
        this.panel.load();
    }

    @Override
    public String getTitle() {
        return "Resource packs";
    }

    @Override
    public String getTooltip() {
        return "Resource packs of the game, in the order it applies them";
    }

    @Override
    public Icon getIcon() {
        return Icons.RESOURCES_ROOT;
    }

    @Override
    public Component getComponent() {
        return this.panel;
    }

    @Override
    public NavigationTarget getNavigationTarget() {
        return new NavigationTarget.ResourcePacks();
    }

    @Override
    public void dispose() {
        this.panel.dispose();
    }
}
