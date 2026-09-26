package com.github.minecraft_ta.totalDebugCompanion.model;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.ui.EditorContext;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.catalog.WorldsPanel;

import javax.swing.Icon;
import java.awt.Component;

/** A tab listing the pack's worlds with their datapacks and server configuration. */
public final class WorldsView implements IEditorPanel {
    private final WorldsPanel panel;

    public WorldsView(EditorContext context) {
        this.panel = new WorldsPanel(context.project().profile().workspaceDirectory(), context.project().catalog(),
                context.navigation()::navigate);
    }

    /** Reads the worlds again. */
    public void refresh() {
        this.panel.load();
    }

    @Override
    public String getTitle() {
        return "Worlds";
    }

    @Override
    public String getTooltip() {
        return "Worlds of the game with their datapacks and server configuration";
    }

    @Override
    public Icon getIcon() {
        return Icons.WEB;
    }

    @Override
    public Component getComponent() {
        return this.panel;
    }

    @Override
    public NavigationTarget getNavigationTarget() {
        return new NavigationTarget.Worlds();
    }
}
