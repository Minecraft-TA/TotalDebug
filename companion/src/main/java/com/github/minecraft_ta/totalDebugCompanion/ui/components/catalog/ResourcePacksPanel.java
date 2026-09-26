package com.github.minecraft_ta.totalDebugCompanion.ui.components.catalog;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.catalog.CatalogIndex;
import com.github.minecraft_ta.totalDebugCompanion.catalog.ModResources;
import com.github.minecraft_ta.totalDebugCompanion.catalog.PackCatalogService;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.pack.ResourceEdits;
import com.github.minecraft_ta.totalDebugCompanion.pack.ResourcePacks;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.Tooltip;
import com.github.minecraft_ta.totalDebugCompanion.ui.UiMetrics;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryLabel;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryText;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.DynamicMatteBorder;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeColors;
import com.github.minecraft_ta.totaldebug.storage.PackCatalog;

import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.event.HierarchyEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/**
 * The pack's resource packs: the enabled ones in the order the game applies them, highest first, then the ones in
 * {@code resourcepacks} that are not enabled. The selected pack's files are listed beside them; a file that a lower
 * pack or a mod also supplies names what it overrides.
 */
public final class ResourcePacksPanel extends JPanel {
    private static final String FILES_CARD = "files";
    private static final String MESSAGE_CARD = "message";

    /** A row of the pack list: a heading or a pack. */
    private sealed interface Row permits Heading, PackRow {
    }

    private record Heading(String title) implements Row {
    }

    private record PackRow(ResourcePacks.Pack pack) implements Row {
    }

    private final Path workspace;
    private final PackCatalogService catalog;
    private final ResourceEdits edits;
    private final DefaultListModel<Row> rows = new DefaultListModel<>();
    private final JList<Row> packList = new JList<>(this.rows);
    private final ResourceBrowser browser;
    private final JLabel message = new JLabel();
    private final JPanel cards = new JPanel(new CardLayout());
    /** What each pack's files override, by pack id, once worked out. */
    private final Map<String, Map<String, String>> overrides = new HashMap<>();
    private List<ResourcePacks.Pack> packs = List.of();
    private String selectedId;
    private long generation;

    public ResourcePacksPanel(Path workspace, PackCatalogService catalog, ResourceEdits edits, Consumer<NavigationTarget> navigator) {
        super(new BorderLayout());
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.edits = Objects.requireNonNull(edits, "edits");
        this.browser = new ResourceBrowser(navigator, category -> { });

        this.packList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.packList.setCellRenderer((list, row, index, selected, focused) -> render(list, row, selected));
        ToolTipManager.sharedInstance().registerComponent(this.packList);
        this.packList.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) return;
            Row row = this.packList.getSelectedValue();
            if (row instanceof Heading) {
                // Headings are not packs; the selection moves to the pack below.
                int next = this.packList.getSelectedIndex() + 1;
                if (next < this.rows.size()) this.packList.setSelectedIndex(next);
                return;
            }
            if (row instanceof PackRow pack) select(pack.pack());
        });
        ContextMenus.installList(this.packList, this::menu);
        JScrollPane packScroll = new JScrollPane(this.packList);
        packScroll.setBorder(DynamicMatteBorder.rule(0, 0, 0, 1));
        packScroll.setPreferredSize(new Dimension(190, 0));
        packScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(packScroll, BorderLayout.WEST);

        this.message.setVerticalAlignment(JLabel.TOP);
        this.message.setBorder(UiMetrics.messagePadding());
        this.cards.add(this.browser, FILES_CARD);
        this.cards.add(this.message, MESSAGE_CARD);
        add(this.cards, BorderLayout.CENTER);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) load();
        });
        load();
    }

    /** Reads the packs again, keeping the selected one. */
    public void load() {
        long current = ++this.generation;
        CompletableFuture.supplyAsync(() -> {
            try {
                return ResourcePacks.list(this.workspace, this.edits.packStack());
            } catch (IOException exception) {
                throw new CompletionException(exception);
            }
        }).whenComplete((packs, failure) -> SwingUtilities.invokeLater(() -> {
            if (current != this.generation) return;
            if (failure != null) {
                showMessage("Could not list the resource packs: " + message(failure));
                return;
            }
            show(packs);
        }));
    }

    private void show(List<ResourcePacks.Pack> packs) {
        this.packs = List.copyOf(packs);
        this.overrides.clear();
        this.rows.clear();
        String heading = null;
        int keep = -1;
        int managed = -1;
        for (ResourcePacks.Pack pack : packs) {
            String group = pack.enabled() ? "Enabled" : "Available";
            if (!group.equals(heading)) {
                this.rows.addElement(new Heading(group));
                heading = group;
            }
            if (pack.id().equals(this.selectedId)) keep = this.rows.size();
            if (pack.managed()) managed = this.rows.size();
            this.rows.addElement(new PackRow(pack));
        }
        int select = keep >= 0 ? keep : managed >= 0 ? managed : this.rows.size() > 1 ? 1 : -1;
        if (select >= 0) this.packList.setSelectedIndex(select);
        else showMessage("This game has no resource packs yet.");
    }

    private void select(ResourcePacks.Pack pack) {
        this.selectedId = pack.id();
        if (pack.source() == null) {
            showMessage(pack.tried() ? "Holds what Companion tries in the running game; the Changes page lists it."
                    : pack.id().equals("vanilla") || pack.id().equals("mod_resources")
                    ? "The game builds this pack from Minecraft's and the mods' own files; each mod's page lists its resources."
                    : "The game supplies this pack; its files are not in the game directory.");
            return;
        }
        long current = this.generation;
        CompletableFuture.supplyAsync(() -> {
            try {
                return ModResources.list(pack.source());
            } catch (IOException exception) {
                throw new CompletionException(exception);
            }
        }).whenComplete((resources, failure) -> SwingUtilities.invokeLater(() -> {
            if (current != this.generation || !pack.id().equals(this.selectedId)) return;
            if (failure != null) {
                showMessage("Could not read " + pack.title() + ": " + message(failure));
                return;
            }
            if (resources.isEmpty()) {
                showMessage(pack.title() + " holds no resources.");
                return;
            }
            this.browser.setNotes(this.overrides.getOrDefault(pack.id(), Map.of()));
            this.browser.setResources(resources);
            ((CardLayout) this.cards.getLayout()).show(this.cards, FILES_CARD);
            if (pack.enabled() && !this.overrides.containsKey(pack.id())) findOverrides(pack, resources, current);
        }));
    }

    /** Works out which lower pack or mod each file of an enabled pack overrides, then shows it. */
    private void findOverrides(ResourcePacks.Pack pack, List<ModResources.Resource> resources, long current) {
        List<ResourcePacks.Pack> below = new ArrayList<>();
        boolean after = false;
        for (ResourcePacks.Pack candidate : this.packs) {
            if (!candidate.enabled()) continue;
            if (after) below.add(candidate);
            if (candidate.id().equals(pack.id())) after = true;
        }
        CatalogIndex index = this.catalog.index().orElse(null);
        CompletableFuture.supplyAsync(() -> overrides(resources, below, index)).whenComplete((found, failure) ->
                SwingUtilities.invokeLater(() -> {
                    if (current != this.generation || failure != null) return;
                    this.overrides.put(pack.id(), found);
                    if (pack.id().equals(this.selectedId)) this.browser.setNotes(found);
                }));
    }

    /** For each file, what the highest lower pack or mod supplying the same path is called. Blocking. */
    private static Map<String, String> overrides(List<ModResources.Resource> resources, List<ResourcePacks.Pack> below,
                                                 CatalogIndex index) {
        Set<String> remaining = new HashSet<>();
        for (ModResources.Resource resource : resources) remaining.add(resource.path());
        Map<String, String> found = new HashMap<>();
        for (ResourcePacks.Pack pack : below) {
            if (remaining.isEmpty()) break;
            if (pack.source() != null) {
                claim(List.of(pack.source()), "overrides " + pack.title(), remaining, found);
            } else if (pack.id().equals("mod_resources") || pack.id().equals("vanilla")) {
                if (index == null) continue;
                for (PackCatalog.Mod mod : index.mods()) {
                    boolean vanilla = mod.id().equals("minecraft");
                    if (vanilla != pack.id().equals("vanilla")) continue;
                    claim(index.resourceFiles(mod.id()), "overrides " + mod.name(), remaining, found);
                }
            }
        }
        return found;
    }

    /** Names {@code note} for every remaining path that one of {@code files} holds. */
    private static void claim(List<Path> files, String note, Set<String> remaining, Map<String, String> found) {
        for (Path file : files) {
            if (remaining.isEmpty()) return;
            List<String> held = new ArrayList<>();
            try {
                if (Files.isDirectory(file)) {
                    for (String path : remaining) {
                        if (Files.isRegularFile(file.resolve(path))) held.add(path);
                    }
                } else if (Files.isRegularFile(file)) {
                    try (ZipFile zip = new ZipFile(file.toFile())) {
                        for (String path : remaining) {
                            if (zip.getEntry(path) != null) held.add(path);
                        }
                    }
                }
            } catch (IOException unreadable) {
                continue;
            }
            for (String path : held) {
                remaining.remove(path);
                found.put(path, note);
            }
        }
    }

    private Component render(JList<? extends Row> list, Row row, boolean selected) {
        PrimarySecondaryLabel label = new PrimarySecondaryLabel();
        label.setOpaque(true);
        label.setBorder(UiMetrics.listRowPadding());
        if (row instanceof Heading heading) {
            label.configure(new PrimarySecondaryText("", heading.title()), null, list.getFont(), false, ThemeColors.text(),
                    list.getBackground());
            label.setBackground(list.getBackground());
            return label;
        }
        ResourcePacks.Pack pack = ((PackRow) row).pack();
        String kind = pack.managed() || pack.source() == null ? "" : Files.isDirectory(pack.source()) ? "folder" : "zip";
        label.configure(new PrimarySecondaryText(pack.title(), kind), Icons.RESOURCES_ROOT, list.getFont(), selected,
                selected ? list.getSelectionForeground() : ThemeColors.text(),
                selected ? list.getSelectionBackground() : list.getBackground());
        label.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
        Tooltip tooltip = Tooltip.of(pack.title()).detail(pack.source() == null ? pack.id() : Tooltip.shortPath(pack.source()));
        if (pack.managed()) tooltip.text("Companion writes edited resources into this pack");
        tooltip.text(pack.enabled() ? "Enabled" : "Not enabled");
        label.setToolTipText(tooltip.html());
        return label;
    }

    private JPopupMenu menu(int index) {
        if (index < 0 || !(this.rows.get(index) instanceof PackRow row) || row.pack().source() == null) return null;
        Path source = row.pack().source();
        JPopupMenu menu = new JPopupMenu();
        menu.add(ContextMenus.copyAction("Copy Path", source.toString()));
        menu.add(ContextMenus.action("Show in Explorer", null, null, () -> {
            try {
                Desktop.getDesktop().browseFileDirectory(source.toFile());
            } catch (UnsupportedOperationException exception) {
                try {
                    Desktop.getDesktop().open(source.getParent().toFile());
                } catch (IOException ignored) {
                    // The path stays available through Copy Path.
                }
            }
        }));
        return menu;
    }

    private void showMessage(String text) {
        this.message.setText(text);
        ((CardLayout) this.cards.getLayout()).show(this.cards, MESSAGE_CARD);
    }

    private static String message(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    public void dispose() {
        this.browser.dispose();
    }
}
