package com.github.minecraft_ta.totalDebugCompanion.ui.components.global;

import com.github.minecraft_ta.totalDebugCompanion.CompanionApp;
import com.github.minecraft_ta.totalDebugCompanion.session.CompanionProfile;
import com.github.minecraft_ta.totalDebugCompanion.session.PrismInstances;
import com.github.minecraft_ta.totalDebugCompanion.session.ProjectRegistry;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** One active project. Disk discovery and icon decoding happen outside the EDT. */
public final class ProjectSelector extends JMenu {
    private record Row(ProjectRegistry.Project project, Icon icon) { }
    private long menuRequest;

    public ProjectSelector() {
        setMargin(new Insets(4, 10, 4, 12));
        addMenuListener(new MenuListener() {
            public void menuSelected(MenuEvent event) { loadMenu(); }
            public void menuDeselected(MenuEvent event) { menuRequest++; }
            public void menuCanceled(MenuEvent event) { menuRequest++; }
        });
        refresh();
    }

    public void refresh() {
        CompanionProfile current = CompanionApp.currentProject();
        String name = current == null ? "Open project" : CompanionApp.projects().stream()
                .filter(project -> project.profile().equals(current)).map(ProjectRegistry.Project::name)
                .findFirst().orElseGet(() -> ProjectRegistry.defaultName(current));
        setText(shorten(name, 34) + "  ⌄");
        setToolTipText(current == null ? "Open a Minecraft instance" : name + " — " + current.workspaceDirectory());
        setEnabled(!CompanionApp.isSwitchingProjects());
    }

    private void loadMenu() {
        long request = ++this.menuRequest;
        removeAll();
        add("Loading projects…").setEnabled(false);
        List<ProjectRegistry.Project> projects = CompanionApp.projects();
        CompletableFuture.supplyAsync(() -> projects.stream().map(project -> new Row(project, icon(project.profile()))).toList())
                .thenAccept(rows -> SwingUtilities.invokeLater(() -> {
                    if (request != this.menuRequest) return;
                    removeAll();
                    action("Open instance…", this::chooseDirectory);
                    action("Prism instances…", this::choosePrism);
                    if (!rows.isEmpty()) {
                        addSeparator();
                        add("Recent projects").setEnabled(false);
                        for (Row row : rows) addProject(row);
                        addSeparator();
                        rows.stream().map(Row::project).filter(project -> project.profile().equals(CompanionApp.currentProject()))
                                .findFirst().ifPresent(this::addOptions);
                        var remove = new JMenu("Remove from recent projects");
                        for (Row row : rows) {
                            var project = row.project();
                            if (!project.profile().equals(CompanionApp.currentProject()))
                                remove.add(project.name()).addActionListener(event -> finish(CompanionApp.forgetProject(project.profile().id())));
                        }
                        remove.setEnabled(remove.getItemCount() > 0);
                        add(remove);
                    }
                    revalidate();
                    getPopupMenu().pack();
                }));
    }

    private void addProject(Row row) {
        var project = row.project();
        boolean selected = project.profile().equals(CompanionApp.currentProject());
        String state = selected ? (CompanionApp.isConnected() ? "Connected" : "Selected · Offline") : "";
        var item = new JMenuItem("<html>" + html(shorten(project.name(), 48))
                + (state.isEmpty() ? "" : " <small>· " + state + "</small>")
                + "<br><small>" + html(shortenPath(project.profile().workspaceDirectory())) + "</small></html>", row.icon());
        item.setIconTextGap(10);
        item.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 16));
        item.setToolTipText(project.profile().workspaceDirectory().toString());
        item.addActionListener(event -> open(project.profile()));
        add(item);
    }

    private void addOptions(ProjectRegistry.Project project) {
        action("Rename project…", () -> {
            String name = JOptionPane.showInputDialog(getTopLevelAncestor(), "Project name", project.name());
            if (name != null && !name.isBlank()) finish(CompanionApp.renameProject(project.profile().id(), name));
        });
        var reset = add("Reset to automatic name");
        reset.setEnabled(project.nameOverride() != null);
        reset.addActionListener(event -> finish(CompanionApp.renameProject(project.profile().id(), null)));
    }

    private void action(String title, Runnable action) {
        add(title).addActionListener(event -> action.run());
    }

    private void chooseDirectory() {
        var chooser = new JFileChooser();
        chooser.setDialogTitle("Open Minecraft instance");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(getTopLevelAncestor()) == JFileChooser.APPROVE_OPTION) {
            Path selected = chooser.getSelectedFile().toPath();
            finish(CompletableFuture.supplyAsync(() -> PrismInstances.gameDirectory(selected))
                    .thenCompose(game -> CompanionApp.openProject(CompanionProfile.forGame(game))));
        }
    }

    private void choosePrism() {
        CompletableFuture.supplyAsync(() -> {
            try { return PrismInstances.discover(PrismInstances.home()); }
            catch (IOException failure) { throw new java.util.concurrent.CompletionException(failure); }
        }).whenComplete((profiles, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) { showFailure(failure); return; }
            if (profiles.isEmpty()) {
                JOptionPane.showMessageDialog(getTopLevelAncestor(), "No Prism instances found in " + PrismInstances.home()
                        + ". Use Open instance to choose another location.");
                return;
            }
            var choices = profiles.stream().map(profile -> new ProjectRegistry.Project(null, profile)).toArray(ProjectRegistry.Project[]::new);
            var list = new JList<>(choices);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setVisibleRowCount(Math.min(10, choices.length));
            list.setCellRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> view, Object value, int index, boolean selected, boolean focus) {
                    return super.getListCellRendererComponent(view, ((ProjectRegistry.Project) value).name(), index, selected, focus);
                }
            });
            list.setSelectedIndex(0);
            if (JOptionPane.showConfirmDialog(getTopLevelAncestor(), new JScrollPane(list), "Prism instances", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION && list.getSelectedValue() != null)
                open(list.getSelectedValue().profile());
        }));
    }

    private void open(CompanionProfile profile) { finish(CompanionApp.openProject(profile)); }

    private void finish(CompletableFuture<Void> operation) {
        setEnabled(false);
        operation.whenComplete((ignored, failure) -> SwingUtilities.invokeLater(() -> {
            refresh();
            if (failure != null) showFailure(failure);
        }));
    }

    private void showFailure(Throwable failure) {
        while (failure.getCause() != null) failure = failure.getCause();
        JOptionPane.showMessageDialog(getTopLevelAncestor(), failure.getMessage(), "Unable to open project", JOptionPane.ERROR_MESSAGE);
    }

    private static Icon icon(CompanionProfile profile) {
        try {
            Path path = PrismInstances.iconFile(profile);
            BufferedImage original = path == null ? null : ImageIO.read(path.toFile());
            if (original == null) return null;
            var scaled = new BufferedImage(28, 28, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = scaled.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double scale = 28.0 / Math.max(original.getWidth(), original.getHeight());
            int width = Math.max(1, (int) (original.getWidth() * scale));
            int height = Math.max(1, (int) (original.getHeight() * scale));
            graphics.drawImage(original, (28 - width) / 2, (28 - height) / 2, width, height, null);
            graphics.dispose();
            return new ImageIcon(scaled);
        } catch (IOException | RuntimeException failure) { return null; }
    }

    private static String shortenPath(Path path) {
        String value = path.toString();
        String home = System.getProperty("user.home");
        if (value.startsWith(home + java.io.File.separator)) value = "~" + value.substring(home.length());
        return value.length() > 68 ? "…" + value.substring(value.length() - 67) : value;
    }
    private static String shorten(String value, int limit) { return value.length() > limit ? value.substring(0, limit - 1) + "…" : value; }
    private static String html(String value) { return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
}
