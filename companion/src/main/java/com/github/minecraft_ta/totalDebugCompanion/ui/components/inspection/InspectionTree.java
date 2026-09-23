package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.inspection.InspectionDiff;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.UiMetrics;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryLabel;
import com.github.minecraft_ta.totalDebugCompanion.ui.presentation.PrimarySecondaryText;
import com.github.minecraft_ta.totalDebugCompanion.ui.speedsearch.SpeedSearch;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Aspect;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Statement;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import javax.swing.Icon;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.AbstractAction;
import javax.swing.JComponent;

/**
 * One tree for an inspection: the diagnosis with its evidence first, then each aspect with its facts. Every row
 * offers the same actions: follow its link with Enter or a double click, open linked code, and copy.
 */
public final class InspectionTree extends JTree {
    static final int MAX_ROW_TEXT = 400;

    /** What the tree asks its owner to do. */
    public interface Actions {
        void open(Link link);

        void openCode(CodeRef code);
    }

    sealed interface Row permits DiagnosisRow, StatementRow, EvidenceRow, RuleRow, AspectRow, FactRow, NoteRow {
        String text();
    }

    record DiagnosisRow(Diagnosis diagnosis) implements Row {
        @Override public String text() { return this.diagnosis.headline(); }
    }

    record StatementRow(Statement statement) implements Row {
        @Override public String text() { return this.statement.text(); }
    }

    record EvidenceRow(String path, Fact fact) implements Row {
        @Override public String text() { return this.fact.label() + ": " + this.fact.value(); }
    }

    record RuleRow(String rule, CodeRef code) implements Row {
        @Override public String text() { return "Rule: " + this.rule; }
    }

    record AspectRow(Aspect aspect) implements Row {
        @Override public String text() { return this.aspect.title(); }
    }

    record FactRow(String path, Fact fact, Presentation presentation, InspectionDiff.Entry change) implements Row {
        @Override public String text() { return this.fact.label() + ": " + this.fact.value(); }
    }

    record NoteRow(String text, boolean warning) implements Row {
    }

    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel model = new DefaultTreeModel(this.root);
    private final Actions actions;

    public InspectionTree(Actions actions) {
        this.actions = Objects.requireNonNull(actions, "actions");
        setModel(this.model);
        setRootVisible(false);
        setShowsRootHandles(true);
        setRowHeight(UiMetrics.TREE_ROW_HEIGHT);
        putClientProperty("JTree.wideSelection", true);
        setCellRenderer(new Renderer());
        SpeedSearch.install(this, path -> path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof Row row ? row.text() : "");
        ContextMenus.installTree(this, this::menu);
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && event.getButton() == MouseEvent.BUTTON1) {
                    TreePath path = getPathForLocation(event.getX(), event.getY());
                    if (path != null && activate(path)) event.consume();
                }
            }
        });
        getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "followLink");
        getActionMap().put("followLink", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                TreePath path = getSelectionPath();
                if (path != null && !activate(path)) {
                    if (isExpanded(path)) collapsePath(path); else expandPath(path);
                }
            }
        });
    }

    /**
     * Shows an inspection. {@code changes} marks facts that differ from a baseline; {@code focus} selects the matching
     * fact key, such as the side a player pointed at.
     */
    public void show(Inspection inspection, Map<String, InspectionDiff.Entry> changes, String focus) {
        Objects.requireNonNull(inspection, "inspection");
        this.root.removeAllChildren();
        Map<String, Fact> facts = new HashMap<>();
        for (Aspect aspect : inspection.aspects()) {
            for (Fact fact : aspect.facts()) {
                index(aspect.id() + "/" + fact.key(), fact, facts);
            }
        }
        Diagnosis diagnosis = inspection.diagnosis();
        DefaultMutableTreeNode diagnosisNode = null;
        if (diagnosis != null) {
            diagnosisNode = new DefaultMutableTreeNode(new DiagnosisRow(diagnosis));
            for (Statement statement : diagnosis.statements()) {
                DefaultMutableTreeNode statementNode = new DefaultMutableTreeNode(new StatementRow(statement));
                for (String path : statement.facts()) {
                    Fact fact = facts.get(path);
                    if (fact != null) {
                        statementNode.add(new DefaultMutableTreeNode(new EvidenceRow(path, fact)));
                    }
                }
                if (!statement.rule().isEmpty()) {
                    statementNode.add(new DefaultMutableTreeNode(new RuleRow(statement.rule(), statement.ruleCode())));
                }
                diagnosisNode.add(statementNode);
            }
            this.root.add(diagnosisNode);
        }
        DefaultMutableTreeNode focused = null;
        for (Aspect aspect : inspection.aspects()) {
            DefaultMutableTreeNode aspectNode = new DefaultMutableTreeNode(new AspectRow(aspect));
            if (aspect.failed()) {
                aspectNode.add(new DefaultMutableTreeNode(new NoteRow("Provider failed: " + aspect.error(), true)));
            }
            for (Fact fact : aspect.facts()) {
                String path = aspect.id() + "/" + fact.key();
                DefaultMutableTreeNode node = factNode(path, fact, aspect.presentation(), changes);
                aspectNode.add(node);
                if (!focus.isEmpty() && aspect.presentation() == Presentation.FACES && fact.key().equals(focus)) {
                    focused = node;
                }
            }
            if (aspect.truncated()) {
                aspectNode.add(new DefaultMutableTreeNode(new NoteRow("Showing " + aspect.facts().size() + " of "
                        + aspect.totalFacts(), false)));
            }
            this.root.add(aspectNode);
        }
        this.model.reload();
        if (diagnosisNode != null) {
            expandPath(new TreePath(diagnosisNode.getPath()));
        }
        for (int index = 0; index < this.root.getChildCount(); index++) {
            expandPath(new TreePath(((DefaultMutableTreeNode) this.root.getChildAt(index)).getPath()));
        }
        if (focused != null) {
            TreePath path = new TreePath(focused.getPath());
            setSelectionPath(path);
            scrollPathToVisible(path);
        } else if (getRowCount() > 0) {
            setSelectionRow(0);
        }
    }

    public void clear() {
        this.root.removeAllChildren();
        this.model.reload();
    }

    /** Selects the fact whose key matches {@code focus} in a faces aspect, when present. */
    public void focus(String focus) {
        if (focus == null || focus.isEmpty()) return;
        for (int index = 0; index < getRowCount(); index++) {
            TreePath path = getPathForRow(index);
            if (path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                    && node.getUserObject() instanceof FactRow row
                    && row.presentation() == Presentation.FACES && row.fact().key().equals(focus)) {
                setSelectionPath(path);
                scrollPathToVisible(path);
                return;
            }
        }
    }

    private static void index(String path, Fact fact, Map<String, Fact> facts) {
        facts.put(path, fact);
        for (Fact child : fact.children()) {
            index(path + "/" + child.key(), child, facts);
        }
    }

    private static DefaultMutableTreeNode factNode(String path, Fact fact, Presentation presentation,
                                                  Map<String, InspectionDiff.Entry> changes) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(new FactRow(path, fact, presentation, changes.get(path)));
        for (Fact child : fact.children()) {
            node.add(factNode(path + "/" + child.key(), child, Presentation.FACTS, changes));
        }
        if (fact.truncated()) {
            node.add(new DefaultMutableTreeNode(new NoteRow("Showing " + fact.children().size() + " of "
                    + fact.totalChildren(), false)));
        }
        return node;
    }

    /** Follows the row's primary link; returns false when the row has none. */
    boolean activate(TreePath path) {
        Row row = row(path);
        if (row instanceof RuleRow rule && rule.code() != null) {
            this.actions.openCode(rule.code());
            return true;
        }
        List<Link> links = links(row);
        if (links.isEmpty()) {
            return false;
        }
        this.actions.open(links.getFirst());
        return true;
    }

    JPopupMenu menu(TreePath path) {
        JPopupMenu menu = new JPopupMenu();
        Row row = row(path);
        if (row == null) return menu;
        for (Link link : links(row)) {
            String name = link.subject() != null ? "Inspect " + link.label() : "Open class " + simpleName(link.code());
            menu.add(new JMenuItem(ContextMenus.action(name, link.subject() != null ? Icons.INSPECT : Icons.JUMP_TO_SOURCE,
                    null, () -> this.actions.open(link))));
        }
        if (row instanceof RuleRow rule && rule.code() != null) {
            menu.add(new JMenuItem(ContextMenus.action("Open rule code", Icons.JUMP_TO_SOURCE, null,
                    () -> this.actions.openCode(rule.code()))));
        }
        if (menu.getComponentCount() > 0) menu.addSeparator();
        menu.add(ContextMenus.defaultCopy(ContextMenus.copyAction("Copy", row.text())));
        for (Link link : links(row)) {
            if (link.subject() != null) {
                menu.add(ContextMenus.copyAction("Copy reference to " + link.label(), link.subject().format()));
            }
        }
        return menu;
    }

    private static List<Link> links(Row row) {
        return switch (row) {
            case FactRow fact -> fact.fact().links();
            case EvidenceRow evidence -> evidence.fact().links();
            case StatementRow statement -> statement.statement().links();
            case AspectRow aspect -> aspect.aspect().links();
            case null, default -> List.of();
        };
    }

    private static Row row(TreePath path) {
        return path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof Row row ? row : null;
    }

    static String simpleName(CodeRef code) {
        String name = code.binaryName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    static String evidenceLabel(EvidenceKind kind) {
        return switch (kind) {
            case CURRENT_FACT -> "Fact";
            case REPORTED_REASON -> "Reported";
            case DERIVED_RESULT -> "Derived";
            case OBSERVED_BEHAVIOR -> "Observed";
            case POSSIBLE_EXPLANATION -> "Possible";
        };
    }

    static String evidenceDescription(EvidenceKind kind) {
        return switch (kind) {
            case CURRENT_FACT -> "Read directly from the current state";
            case REPORTED_REASON -> "Reported by the inspected object";
            case DERIVED_RESULT -> "Computed from the current state under a known rule; nothing was moved or observed";
            case OBSERVED_BEHAVIOR -> "Observed during a recording";
            case POSSIBLE_EXPLANATION -> "Plausible, but the full conditions are unknown";
        };
    }

    static Icon stateIcon(Diagnosis.State state) {
        return switch (state) {
            case WORKING -> Icons.SUCCESS;
            case WAITING -> Icons.WARNING;
            case BLOCKED -> Icons.ERROR;
            case IDLE, UNKNOWN -> Icons.INFORMATION;
        };
    }

    static Icon toneIcon(Tone tone) {
        return switch (tone) {
            case POSITIVE -> Icons.SUCCESS;
            case NEGATIVE -> Icons.WARNING;
            case NEUTRAL, MUTED -> null;
        };
    }

    static String clip(String text) {
        return text.length() <= MAX_ROW_TEXT ? text : text.substring(0, MAX_ROW_TEXT - 1) + "…";
    }

    private static final class Renderer extends DefaultTreeCellRenderer {
        private final PrimarySecondaryLabel label = new PrimarySecondaryLabel();

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
                                                      boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
            if (!(value instanceof DefaultMutableTreeNode node) || !(node.getUserObject() instanceof Row content)) {
                return this;
            }
            PrimarySecondaryText text;
            Icon icon;
            String tooltip;
            switch (content) {
                case DiagnosisRow diagnosis -> {
                    text = new PrimarySecondaryText(diagnosis.diagnosis().headline(), "Diagnosis");
                    icon = stateIcon(diagnosis.diagnosis().state());
                    tooltip = null;
                }
                case StatementRow statement -> {
                    EvidenceKind kind = statement.statement().evidence();
                    text = new PrimarySecondaryText(clip(statement.statement().text()), evidenceLabel(kind));
                    icon = null;
                    tooltip = evidenceDescription(kind);
                }
                case EvidenceRow evidence -> {
                    text = new PrimarySecondaryText(clip(evidence.text()), "Evidence");
                    icon = toneIcon(evidence.fact().tone());
                    tooltip = evidence.path();
                }
                case RuleRow rule -> {
                    text = new PrimarySecondaryText(rule.text(), rule.code() == null ? "" : simpleName(rule.code()));
                    icon = Icons.JUMP_TO_SOURCE;
                    tooltip = rule.code() == null ? null : rule.code().binaryName();
                }
                case AspectRow aspect -> {
                    Aspect data = aspect.aspect();
                    String secondary = data.failed() ? "Failed" : data.truncated()
                            ? data.facts().size() + " of " + data.totalFacts() : "";
                    text = new PrimarySecondaryText(data.title(), secondary);
                    icon = data.failed() ? Icons.ERROR : Icons.INSPECT;
                    tooltip = data.providerId();
                }
                case FactRow fact -> {
                    text = factText(fact);
                    icon = toneIcon(fact.fact().tone());
                    tooltip = factTooltip(fact);
                }
                case NoteRow note -> {
                    text = PrimarySecondaryText.primary(note.text());
                    icon = note.warning() ? Icons.ERROR : Icons.INFORMATION;
                    tooltip = null;
                }
            }
            this.label.configure(text, icon, tree.getFont(), selected, getTextSelectionColor(),
                    getBackgroundSelectionColor(), tree);
            this.label.setToolTipText(tooltip);
            return this.label;
        }

        private static PrimarySecondaryText factText(FactRow row) {
            Fact fact = row.fact();
            String primary = fact.value().isEmpty() ? fact.label() : fact.label() + ": " + fact.value();
            StringBuilder secondary = new StringBuilder();
            if (!fact.tag().isEmpty()) secondary.append(fact.tag());
            if (fact.evidence() != EvidenceKind.CURRENT_FACT) {
                if (!secondary.isEmpty()) secondary.append(" · ");
                secondary.append(evidenceLabel(fact.evidence()));
            }
            InspectionDiff.Entry change = row.change();
            if (change != null && change.change() != InspectionDiff.Change.UNCHANGED) {
                if (!secondary.isEmpty()) secondary.append(" · ");
                secondary.append(switch (change.change()) {
                    case CHANGED -> "was " + clip(change.left().value());
                    case ADDED -> "new";
                    case REMOVED -> "removed";
                    case UNCHANGED -> "";
                });
            }
            return new PrimarySecondaryText(clip(primary), secondary.toString());
        }

        private static String factTooltip(FactRow row) {
            Fact fact = row.fact();
            String tooltip = fact.value().length() > MAX_ROW_TEXT ? fact.value() : null;
            if (fact.evidence() != EvidenceKind.CURRENT_FACT) {
                String description = evidenceDescription(fact.evidence());
                tooltip = tooltip == null ? description : description + "\n" + tooltip;
            }
            return tooltip;
        }
    }
}
