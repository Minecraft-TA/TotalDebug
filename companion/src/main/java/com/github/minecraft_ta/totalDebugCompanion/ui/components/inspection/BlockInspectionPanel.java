package com.github.minecraft_ta.totalDebugCompanion.ui.components.inspection;

import com.github.minecraft_ta.totalDebugCompanion.Icons;
import com.github.minecraft_ta.totalDebugCompanion.ui.ContextMenus;
import com.github.minecraft_ta.totalDebugCompanion.ui.PopupElements;
import com.github.minecraft_ta.totalDebugCompanion.ui.components.FlatIconButton;
import com.github.minecraft_ta.totalDebugCompanion.ui.theme.ThemeColors;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockInspection;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.*;

/** Typed presentation of a captured block. It performs no game requests or file work. */
public final class BlockInspectionPanel extends JPanel {
    private final Consumer<String> openClass;
    private BlockInspection capture;
    private Map<String, BufferedImage> images = Map.of();
    private boolean sourceAvailable;
    private final JPanel content = new JPanel();

    public BlockInspectionPanel(Consumer<String> openClass) {
        super(new BorderLayout());
        this.openClass = openClass;
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 18, 18));
        var scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll);
    }

    public void showCapture(BlockInspection capture, boolean sourceAvailable) {
        this.capture = capture;
        this.sourceAvailable = sourceAvailable;
        rebuild();
    }

    public void showImages(Map<String, BufferedImage> images) {
        this.images = images;
        rebuild();
    }

    public void clear() {
        capture = null;
        images = Map.of();
        content.removeAll();
        revalidate();
        repaint();
    }

    private void rebuild() {
        if (capture == null) return;
        content.removeAll();
        JPanel identity = new JPanel(new BorderLayout(16, 0));
        JLabel preview = new JLabel(Icons.IMAGE_FILE, SwingConstants.CENTER);
        preview.setPreferredSize(new Dimension(128, 128));
        var image = images.get(capture.blockId());
        if (image != null) preview.setIcon(new ImageIcon(image));
        preview.setToolTipText(
                image == null
                        ? "Item preview unavailable"
                        : "Item appearance; placed block state is shown below");
        identity.add(preview, BorderLayout.WEST);
        JPanel names = column();
        JLabel title = PopupElements.label(capture.name());
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        names.add(title);
        names.add(Box.createVerticalStrut(6));
        names.add(muted(capture.modName()));
        JButton id = new JButton(capture.blockId(), Icons.COPY);
        FlatIconButton.configure(id);
        id.setHorizontalAlignment(SwingConstants.LEFT);
        id.setToolTipText("Copy block ID");
        id.addActionListener(ContextMenus.copyAction("Copy block ID", capture.blockId()));
        names.add(id);
        names.add(Box.createVerticalStrut(5));
        var target = capture.target();
        names.add(
                muted(
                        target.x()
                                + ", "
                                + target.y()
                                + ", "
                                + target.z()
                                + "  ·  "
                                + target.dimension()));
        identity.add(names, BorderLayout.CENTER);
        addSection(identity);
        if (!capture.notices().isEmpty()) {
            JPanel notices = column();
            for (String notice : capture.notices()) {
                var label = new JLabel(notice, Icons.INFORMATION, SwingConstants.LEADING);
                label.putClientProperty("html.disable", true);
                notices.add(label);
            }
            addSection(notices);
        }
        if (!capture.properties().isEmpty()) {
            JPanel values = new JPanel(new GridBagLayout());
            GridBagConstraints labelCell = new GridBagConstraints();
            labelCell.gridx = 0;
            labelCell.gridy = 0;
            labelCell.anchor = GridBagConstraints.WEST;
            labelCell.insets = new Insets(0, 0, 5, 24);
            GridBagConstraints valueCell = new GridBagConstraints();
            valueCell.gridx = 1;
            valueCell.gridy = 0;
            valueCell.weightx = 1;
            valueCell.anchor = GridBagConstraints.WEST;
            valueCell.insets = new Insets(0, 0, 5, 0);
            capture.properties().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(
                            entry -> {
                                values.add(muted(entry.getKey()), labelCell);
                                values.add(PopupElements.label(entry.getValue()), valueCell);
                                labelCell.gridy++;
                                valueCell.gridy++;
                            });
            addSection(section("Block state", values));
        }
        if (capture.totalSlots() >= 0) {
            JPanel slots = new JPanel(new GridLayout(0, 9, 4, 4));
            for (var slot : capture.slots())
                slots.add(new SlotButton(slot, images.get(slot.itemId())));
            JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            holder.add(slots);
            addSection(section("Inventory · " + capture.totalSlots() + " slots", holder));
        }
        if (!capture.tanks().isEmpty()) {
            JPanel tanks = column();
            for (var tank : capture.tanks()) {
                tanks.add(PopupElements.label(tank.name()));
                tanks.add(meter(tank.amount(), tank.capacity(), "mB"));
                tanks.add(Box.createVerticalStrut(8));
            }
            addSection(section("Fluids", tanks));
        }
        if (capture.energy() != null) {
            var energy = capture.energy();
            JPanel values = column();
            values.add(meter(energy.stored(), energy.capacity(), "FE"));
            values.add(Box.createVerticalStrut(5));
            values.add(
                    muted(
                            energy.receives()
                                    ? (energy.extracts() ? "Receive and extract" : "Receive only")
                                    : (energy.extracts() ? "Extract only" : "Storage only")));
            addSection(section("Energy", values));
        }
        if (capture.totalSlots() < 0
                && capture.tanks().isEmpty()
                && capture.energy() == null
                && capture.notices().isEmpty())
            addSection(muted("No item, fluid or energy storage exposed on this face"));
        JPanel links = column();
        for (var code : capture.code()) {
            JButton link =
                    PopupElements.link(
                            code.label() + "  ·  " + simpleName(code.binaryName()),
                            Icons.JUMP_TO_SOURCE,
                            () -> openClass.accept(code.binaryName()));
            link.setAlignmentX(LEFT_ALIGNMENT);
            link.setHorizontalAlignment(SwingConstants.LEFT);
            link.setToolTipText(
                    sourceAvailable
                            ? code.binaryName()
                            : "Source navigation is available when indexing finishes");
            link.setEnabled(sourceAvailable);
            links.add(link);
        }
        addSection(section("Code", links));
        revalidate();
        repaint();
    }

    private void addSection(Component component) {
        if (component instanceof JComponent view) {
            view.setAlignmentX(LEFT_ALIGNMENT);
            view.setMaximumSize(new Dimension(Integer.MAX_VALUE, view.getPreferredSize().height));
        }
        content.add(component);
        content.add(Box.createVerticalStrut(18));
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static JPanel section(String name, Component body) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JLabel label = new JLabel(name);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        panel.add(label, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    private static JLabel muted(String text) {
        JLabel label = PopupElements.label(text);
        label.setAlignmentX(LEFT_ALIGNMENT);
        label.setForeground(ThemeColors.secondaryText());
        return label;
    }

    private static JProgressBar meter(int amount, int maximum, String unit) {
        var bar = new JProgressBar(0, Math.max(1, maximum));
        bar.setAlignmentX(LEFT_ALIGNMENT);
        bar.setValue(amount);
        bar.setStringPainted(true);
        bar.setString(String.format("%,d / %,d %s", amount, maximum, unit));
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        return bar;
    }

    private static String simpleName(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static final class SlotButton extends JButton {
        private final int count;

        SlotButton(BlockInspection.Slot slot, BufferedImage image) {
            count = slot.count();
            setPreferredSize(new Dimension(48, 48));
            setMargin(new Insets(4, 4, 4, 4));
            if (image != null && count > 0)
                setIcon(new ImageIcon(image.getScaledInstance(32, 32, Image.SCALE_SMOOTH)));
            else if (count > 0) setIcon(Icons.IMAGE_FILE);
            setToolTipText(
                    "Slot "
                            + slot.index()
                            + ": "
                            + slot.name()
                            + " · "
                            + slot.count()
                            + " / "
                            + slot.limit()
                            + " · "
                            + slot.itemId());
            getAccessibleContext().setAccessibleName(getToolTipText());
            addActionListener(
                    event -> {
                        JPopupMenu menu = new JPopupMenu();
                        JMenuItem name = new JMenuItem(slot.name() + " × " + slot.count());
                        name.putClientProperty("html.disable", true);
                        name.setEnabled(false);
                        menu.add(name);
                        menu.add(ContextMenus.copyAction("Copy item ID", slot.itemId()));
                        menu.show(this, 0, getHeight());
                    });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (count > 0) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setFont(getFont().deriveFont(Font.BOLD, 12f));
                String text = Integer.toString(count);
                int x = getWidth() - g.getFontMetrics().stringWidth(text) - 4, y = getHeight() - 4;
                g.setColor(new Color(0, 0, 0, 200));
                g.drawString(text, x + 1, y + 1);
                g.setColor(Color.WHITE);
                g.drawString(text, x, y);
                g.dispose();
            }
        }
    }
}
