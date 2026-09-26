package com.github.minecraft_ta.totalDebugCompanion.ui.components.catalog;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.catalog.CatalogIndex;
import com.github.minecraft_ta.totalDebugCompanion.catalog.ConfigSources;
import com.github.minecraft_ta.totalDebugCompanion.catalog.PackCatalogService;
import com.github.minecraft_ta.totalDebugCompanion.catalog.Worlds;
import com.github.minecraft_ta.totalDebugCompanion.navigation.NavigationTarget;
import com.github.minecraft_ta.totalDebugCompanion.pack.ResourceEdits;
import com.github.minecraft_ta.totalDebugCompanion.pack.ResourcePacks;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.Tooltip;
import com.github.minecraft_ta.totalDebugCompanion.ui.UiMetrics;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.TabTitles;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.Tables;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryLabel;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryText;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.DynamicMatteBorder;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeColors;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The pack's worlds, the one played last first, with the open one marked. The selected world's datapacks and server
 * configuration files are listed in tabs; a datapack opens in the Project tree, a configuration file in its own tab.
 */
public final class WorldsPanel extends JPanel {
    private static final String TABS_CARD = "tabs";
    private static final String MESSAGE_CARD = "message";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    /** A datapack of a world: its id, the folder or file it comes from, or null for built-in ones, and its state. */
    private record Datapack(String id, String title, Path source, String state) {
    }

    /** A server configuration file of a world, with the mod it belongs to and when it was written. */
    private record ConfigFile(Path path, String mod, Instant modified) {
    }

    private record Loaded(Worlds.World world, List<Datapack> datapacks, List<ConfigFile> configs) {
    }

    private final Path workspace;
    private final PackCatalogService catalog;
    private final Consumer<NavigationTarget> navigator;
    private final DefaultListModel<Worlds.World> worlds = new DefaultListModel<>();
    private final JList<Worlds.World> worldList = new JList<>(this.worlds);
    private final RowsModel<Datapack> datapackModel = new RowsModel<>(List.of("Pack", "Source", "State"),
            pack -> List.of(pack.title(), source(pack), pack.state()));
    private final RowsModel<ConfigFile> configModel = new RowsModel<>(List.of("File", "Mod", "Changed"),
            file -> List.of(file.path().getFileName().toString(), file.mod(), ChangesPanel.ago(file.modified())));
    private final JTable datapackTable = new JTable(this.datapackModel);
    private final JTable configTable = new JTable(this.configModel);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel message = new JLabel();
    private final JPanel cards = new JPanel(new CardLayout());
    private Path selected;
    private long generation;

    public WorldsPanel(Path workspace, PackCatalogService catalog, Consumer<NavigationTarget> navigator) {
        super(new BorderLayout());
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.navigator = Objects.requireNonNull(navigator, "navigator");

        this.worldList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.worldList.setCellRenderer((list, world, index, selected, focused) -> render(list, world, selected));
        ToolTipManager.sharedInstance().registerComponent(this.worldList);
        this.worldList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && this.worldList.getSelectedValue() != null) select(this.worldList.getSelectedValue());
        });
        JScrollPane worldScroll = new JScrollPane(this.worldList);
        worldScroll.setBorder(DynamicMatteBorder.rule(0, 0, 0, 1));
        worldScroll.setPreferredSize(new Dimension(190, 0));
        worldScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(worldScroll, BorderLayout.WEST);

        this.<Datapack>configure(this.datapackTable, this::openDatapack);
        this.<ConfigFile>configure(this.configTable, file -> this.navigator.accept(new NavigationTarget.LocalFile(file.path())));
        ContextMenus.installTable(this.datapackTable, this::datapackMenu);
        this.message.setVerticalAlignment(JLabel.TOP);
        this.message.setBorder(UiMetrics.messagePadding());
        this.cards.add(this.tabs, TABS_CARD);
        this.cards.add(this.message, MESSAGE_CARD);
        add(this.cards, BorderLayout.CENTER);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) load();
        });
        load();
    }

    /** Reads the worlds again, keeping the selected one. */
    public void load() {
        long current = ++this.generation;
        CompletableFuture.supplyAsync(() -> Worlds.list(this.workspace)).whenComplete((found, failure) ->
                SwingUtilities.invokeLater(() -> {
                    if (current != this.generation || failure != null) return;
                    this.worlds.clear();
                    int keep = 0;
                    for (Worlds.World world : found) {
                        if (world.directory().equals(this.selected)) keep = this.worlds.size();
                        this.worlds.addElement(world);
                    }
                    if (found.isEmpty()) showMessage("This game has no worlds yet.");
                    else this.worldList.setSelectedIndex(keep);
                }));
    }

    private void select(Worlds.World world) {
        this.selected = world.directory();
        long current = this.generation;
        CatalogIndex index = this.catalog.index().orElse(null);
        CompletableFuture.supplyAsync(() -> read(world, index)).whenComplete((loaded, failure) ->
                SwingUtilities.invokeLater(() -> {
                    if (current != this.generation || !world.directory().equals(this.selected)) return;
                    if (failure != null) {
                        showMessage("Could not read " + world.name() + ": " + failure.getMessage());
                        return;
                    }
                    show(loaded);
                }));
    }

    /** The world's datapacks, highest first, and its server configuration files. Blocking. */
    private Loaded read(Worlds.World world, CatalogIndex index) {
        List<Datapack> datapacks = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        Path folder = world.directory().resolve("datapacks");
        for (String id : world.enabledPacks().reversed()) {
            listed.add(id);
            datapacks.add(new Datapack(id, title(id), sourceOf(folder, id), "Enabled"));
        }
        for (String id : world.disabledPacks()) {
            listed.add(id);
            datapacks.add(new Datapack(id, title(id), sourceOf(folder, id), "Disabled"));
        }
        for (Path entry : entries(folder)) {
            String id = "file/" + entry.getFileName();
            if (listed.contains(id)) continue;
            boolean pack = Files.isRegularFile(entry.resolve("pack.mcmeta"))
                    || Files.isRegularFile(entry) && entry.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip");
            if (pack) datapacks.add(new Datapack(id, title(id), entry, "Enabled when the world loads"));
        }
        List<ConfigFile> configs = new ArrayList<>();
        for (Path file : entries(world.directory().resolve("serverconfig"))) {
            if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(".toml")) continue;
            String mod = index == null ? "" : ConfigSources.owner(index, this.workspace, file)
                    .map(owner -> owner.mod().name()).orElse("");
            Instant modified;
            try {
                modified = Files.getLastModifiedTime(file).toInstant();
            } catch (IOException unreadable) {
                modified = Instant.EPOCH;
            }
            configs.add(new ConfigFile(file, mod, modified));
        }
        configs.sort((first, second) -> first.path().getFileName().toString()
                .compareToIgnoreCase(second.path().getFileName().toString()));
        return new Loaded(world, datapacks, configs);
    }

    private static List<Path> entries(Path folder) {
        List<Path> entries = new ArrayList<>();
        if (!Files.isDirectory(folder)) return entries;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            stream.forEach(entries::add);
        } catch (IOException unreadable) {
            // A folder that cannot be listed shows nothing.
        }
        entries.sort((first, second) -> first.getFileName().toString().compareToIgnoreCase(second.getFileName().toString()));
        return entries;
    }

    private static Path sourceOf(Path folder, String id) {
        if (!id.startsWith("file/")) return null;
        Path source = folder.resolve(id.substring("file/".length()));
        return Files.exists(source) ? source : null;
    }

    private static String title(String id) {
        String name = id.startsWith("file/") ? id.substring("file/".length()) : id;
        return name.toLowerCase(Locale.ROOT).endsWith(".zip") ? name.substring(0, name.length() - 4) : name;
    }

    private static String source(Datapack pack) {
        if (pack.id().equals(ResourceEdits.PACK_ID)) return "edited in Companion";
        if (pack.id().equals(ResourcePacks.TRIED_ID)) return "in the game only";
        if (pack.source() == null) return "built in";
        return Files.isDirectory(pack.source()) ? "folder" : "zip";
    }

    private void show(Loaded loaded) {
        this.datapackModel.setRows(loaded.datapacks());
        this.configModel.setRows(loaded.configs());
        this.tabs.removeAll();
        JScrollPane datapackScroll = new JScrollPane(this.datapackTable);
        datapackScroll.setBorder(BorderFactory.createEmptyBorder());
        this.tabs.addTab("Datapacks", Icons.RESOURCES_ROOT, datapackScroll);
        TabTitles.setCounted(this.tabs, 0, "Datapacks", loaded.datapacks().size());
        if (!loaded.configs().isEmpty()) {
            JScrollPane configScroll = new JScrollPane(this.configTable);
            configScroll.setBorder(BorderFactory.createEmptyBorder());
            this.tabs.addTab("Configuration", Icons.CONFIG_FILE, configScroll);
            TabTitles.setCounted(this.tabs, 1, "Configuration", loaded.configs().size());
        }
        ((CardLayout) this.cards.getLayout()).show(this.cards, TABS_CARD);
    }

    private void openDatapack(Datapack pack) {
        if (pack.source() == null) return;
        this.navigator.accept(Files.isDirectory(pack.source()) ? new NavigationTarget.LocalDirectory(pack.source())
                : new NavigationTarget.ArchiveDirectory(pack.source(), ""));
    }

    private JPopupMenu datapackMenu(int row) {
        if (row < 0) return null;
        Datapack pack = this.datapackModel.rows.get(row);
        if (pack.source() == null) return null;
        JPopupMenu menu = new JPopupMenu();
        menu.add(ContextMenus.action("Show in Project", null, null, () -> openDatapack(pack)));
        menu.add(ContextMenus.copyAction("Copy Path", pack.source().toString()));
        menu.add(ContextMenus.action("Show in Explorer", null, null, () -> {
            try {
                Desktop.getDesktop().browseFileDirectory(pack.source().toFile());
            } catch (UnsupportedOperationException exception) {
                try {
                    Desktop.getDesktop().open(pack.source().getParent().toFile());
                } catch (IOException ignored) {
                    // The path stays available through Copy Path.
                }
            }
        }));
        return menu;
    }

    private <T> void configure(JTable table, Consumer<T> open) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Tables.configure(table);
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected, boolean focused,
                                                           int row, int column) {
                super.getTableCellRendererComponent(owner, value, selected, false, row, column);
                setBorder(UiMetrics.cellPadding());
                setForeground(selected ? owner.getSelectionForeground()
                        : column == 0 ? ThemeColors.text() : ThemeColors.secondaryText());
                return this;
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            @SuppressWarnings("unchecked")
            public void mouseClicked(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (row >= 0 && event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    open.accept(((RowsModel<T>) table.getModel()).rows.get(row));
                }
            }
        });
    }

    private Component render(JList<? extends Worlds.World> list, Worlds.World world, boolean selected) {
        PrimarySecondaryLabel label = new PrimarySecondaryLabel();
        String when = world.open() ? "open" : played(world.lastPlayed());
        label.configure(new PrimarySecondaryText(world.name(), when), null, list.getFont(), selected,
                selected ? list.getSelectionForeground() : ThemeColors.text(),
                selected ? list.getSelectionBackground() : list.getBackground());
        label.setOpaque(true);
        label.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
        label.setBorder(UiMetrics.listRowPadding());
        Tooltip tooltip = Tooltip.of(world.name()).detail(Tooltip.shortPath(world.directory()));
        tooltip.fact("Played", world.open() ? "open in the game" : played(world.lastPlayed()));
        label.setToolTipText(tooltip.html());
        return label;
    }

    /** When a world was played last: today, or the day. */
    private static String played(Instant time) {
        if (time.equals(Instant.EPOCH)) return "";
        LocalDate day = time.atZone(ZoneId.systemDefault()).toLocalDate();
        return day.equals(LocalDate.now()) ? "today" : DAY.format(day);
    }

    private void showMessage(String text) {
        this.message.setText(text);
        ((CardLayout) this.cards.getLayout()).show(this.cards, MESSAGE_CARD);
    }

    /** A table of rows, each shown as the texts {@code cells} gives it. */
    private static final class RowsModel<T> extends AbstractTableModel {
        private final List<String> columns;
        private final Function<T, List<String>> cells;
        private List<T> rows = List.of();

        private RowsModel(List<String> columns, Function<T, List<String>> cells) {
            this.columns = columns;
            this.cells = cells;
        }

        void setRows(List<T> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return this.rows.size();
        }

        @Override
        public int getColumnCount() {
            return this.columns.size();
        }

        @Override
        public String getColumnName(int column) {
            return this.columns.get(column);
        }

        @Override
        public Object getValueAt(int row, int column) {
            return this.cells.apply(this.rows.get(row)).get(column);
        }
    }
}
