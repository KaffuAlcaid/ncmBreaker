package com.ncmbreaker.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.ncmbreaker.DarkTheme;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.awt.event.ItemEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.function.BooleanSupplier;

public final class UiStyle {
    private static final String PRIMARY_STYLE =
            "arc: 8; background: #5E6AD2; foreground: #FFFFFF; "
            + "hoverBackground: #6E7AE2; pressedBackground: #4E5AC0; "
            + "borderColor: #5E6AD2; focusedBorderColor: #7E8AF0; "
            + "disabledBackground: #222630; disabledText: #596170; disabledBorderColor: #262B35; "
            + "font: bold";

    private static final String SECONDARY_STYLE =
            "arc: 8; background: #222630; foreground: #ECEFF4; "
            + "hoverBackground: #2A2F3B; pressedBackground: #343B48; "
            + "borderColor: #343B48; focusedBorderColor: #5E6AD2; "
            + "disabledBackground: #181B22; disabledText: #596170; disabledBorderColor: #242933";

    private static final String GHOST_STYLE =
            "arc: 8; background: #00000000; foreground: #9AA2B2; "
            + "hoverBackground: #2A2F3B; pressedBackground: #343B48; "
            + "disabledBackground: #00000000; disabledText: #505766";

    private UiStyle() {
    }

    public static Color muted() {
        return DarkTheme.MUTED;
    }

    public static Color border() {
        return DarkTheme.BORDER_SUBTLE;
    }

    public static void button(AbstractButton button) {
        button.putClientProperty("html.disable", Boolean.TRUE);
        button.setFocusPainted(false);
        button.setMargin(new Insets(6, 12, 6, 12));
        button.setIconTextGap(6);
        button.putClientProperty(FlatClientProperties.STYLE, SECONDARY_STYLE);
    }

    public static JButton button(String text) {
        var button = new JButton(text);
        button(button);
        return button;
    }

    public static JButton button(String text, Icon icon) {
        var button = button(text);
        button.setIcon(icon);
        return button;
    }

    public static JButton primaryButton(String text) {
        var button = new JButton(text);
        primary(button);
        return button;
    }

    public static JButton primaryButton(String text, Icon icon) {
        var button = primaryButton(text);
        button.setIcon(icon);
        return button;
    }

    public static void primary(AbstractButton button) {
        button.putClientProperty("html.disable", Boolean.TRUE);
        button.setFocusPainted(false);
        button.setMargin(new Insets(6, 14, 6, 14));
        button.setIconTextGap(6);
        button.putClientProperty(FlatClientProperties.STYLE, PRIMARY_STYLE);
    }

    public static JButton ghostButton(String text, Icon icon) {
        var button = new JButton(text);
        button.putClientProperty("html.disable", Boolean.TRUE);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_BORDERLESS);
        button.setOpaque(false);
        button.setFocusPainted(false);
        button.setMargin(new Insets(5, 8, 5, 8));
        button.setIconTextGap(6);
        if (icon != null) {
            button.setIcon(icon);
        }
        button.putClientProperty(FlatClientProperties.STYLE, GHOST_STYLE);
        return button;
    }

    public static JButton iconButton(Icon icon, String tooltip) {
        var button = ghostButton("", icon);
        button.setMargin(new Insets(5, 6, 5, 6));
        button.setPreferredSize(new Dimension(32, 32));
        button.setToolTipText(tooltip);
        return button;
    }

    public static JPanel segmentedGroup(AbstractButton... buttons) {
        var wrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        wrapper.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        wrapper.putClientProperty(FlatClientProperties.STYLE,
                "arc: 10; background: #161920; border: 1,1,1,1,#262B35");
        var group = new ButtonGroup();
        for (var btn : buttons) {
            btn.putClientProperty("html.disable", Boolean.TRUE);
            btn.setFocusPainted(false);
            btn.setMargin(new Insets(5, 12, 5, 12));
            group.add(btn);
            wrapper.add(btn);
            updateSegmentStyle(btn);
            btn.addItemListener(event -> {
                if (event.getStateChange() == ItemEvent.SELECTED || event.getStateChange() == ItemEvent.DESELECTED) {
                    updateSegmentStyle(btn);
                }
            });
        }
        return wrapper;
    }

    private static void updateSegmentStyle(AbstractButton button) {
        if (button.isSelected()) {
            button.setOpaque(true);
            button.putClientProperty(FlatClientProperties.BUTTON_TYPE, null);
            button.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 7; background: #232946; foreground: #ECEFF4; "
                    + "selectedBackground: #232946; selectedForeground: #ECEFF4; "
                    + "hoverBackground: #293052; borderColor: #3A4370; font: bold");
        } else {
            button.setOpaque(false);
            button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_BORDERLESS);
            button.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 7; background: #00000000; foreground: #8B93A2; "
                    + "hoverBackground: #222630");
        }
    }

    public static JTextField searchField(String hint) {
        var field = new JTextField();
        field.setMargin(new Insets(6, 8, 6, 8));
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, UiIcons.search());
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, Boolean.TRUE);
        field.putClientProperty(FlatClientProperties.STYLE,
                "arc: 8; background: #222630; borderColor: #343B48; focusedBorderColor: #5E6AD2");
        searchHint(field, hint);
        return field;
    }

    public static void searchHint(JTextField field, String hint) {
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, hint);
        field.setToolTipText(hint);
        field.getAccessibleContext().setAccessibleName(hint);
    }

    public static void textField(JTextField field) {
        field.setMargin(new Insets(6, 10, 6, 10));
        field.putClientProperty(FlatClientProperties.STYLE,
                "arc: 8; background: #222630; borderColor: #343B48; focusedBorderColor: #5E6AD2");
    }

    public static JScrollPane scrollPane(Component content) {
        var scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(content.getBackground() != null ? content.getBackground() : DarkTheme.WINDOW);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    public static JPanel card(LayoutManager layout) {
        var panel = new JPanel(layout);
        panel.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; background: #1A1D24; border: 1,1,1,1,#262B35");
        return panel;
    }

    public static void comboBox(JComboBox<?> combo) {
        combo.putClientProperty(FlatClientProperties.STYLE,
                "arc: 8; background: #222630; borderColor: #343B48; focusedBorderColor: #5E6AD2; padding: 4,8,4,8");
    }

    public static void table(JTable table, int rowHeight) {
        table.setRowHeight(rowHeight);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setGridColor(DarkTheme.BORDER_SUBTLE);
        table.setBackground(DarkTheme.SURFACE);
        table.setForeground(DarkTheme.TEXT);
        table.setSelectionBackground(DarkTheme.SELECTION);
        table.setSelectionForeground(DarkTheme.TEXT);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        var header = new DefaultTableCellRenderer();
        header.setHorizontalAlignment(SwingConstants.LEFT);
        header.setBackground(DarkTheme.SURFACE_SOFT);
        header.setForeground(DarkTheme.MUTED);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(0, 12, 0, 12)));
        table.getTableHeader().setDefaultRenderer(header);
        table.setDefaultRenderer(Object.class, textRenderer());
        table.setDefaultRenderer(String.class, textRenderer());
        table.setDefaultRenderer(Integer.class, mutedNumberRenderer());
    }

    public static void installHeaderCheckBox(
            JTable table,
            int modelColumn,
            BooleanSupplier allSelected,
            BooleanSupplier enabled,
            Runnable onToggle
    ) {
        var checkBox = new JCheckBox();
        checkBox.setHorizontalAlignment(SwingConstants.CENTER);
        checkBox.setOpaque(true);
        var column = table.getColumnModel().getColumn(modelColumn);
        TableCellRenderer headerRenderer = (tbl, value, isSelected, hasFocus, row, col) -> {
            checkBox.setSelected(allSelected.getAsBoolean());
            checkBox.setEnabled(enabled.getAsBoolean());
            checkBox.setBackground(DarkTheme.SURFACE_SOFT);
            checkBox.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE));
            return checkBox;
        };
        column.setHeaderRenderer(headerRenderer);
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int viewCol = table.columnAtPoint(event.getPoint());
                if (viewCol >= 0 && table.convertColumnIndexToModel(viewCol) == modelColumn && enabled.getAsBoolean()) {
                    onToggle.run();
                    table.getTableHeader().repaint();
                }
            }
        });
    }

    public static DefaultTableCellRenderer textRenderer() {
        return new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focus, int row, int column) {
                putClientProperty("html.disable", Boolean.TRUE);
                super.getTableCellRendererComponent(table, value, selected, false, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                setToolTipText(value == null || value.toString().isBlank() ? null : value.toString());
                return this;
            }
        };
    }

    public static DefaultTableCellRenderer mutedNumberRenderer() {
        return new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focus, int row, int column) {
                putClientProperty("html.disable", Boolean.TRUE);
                super.getTableCellRendererComponent(table, value, selected, false, row, column);
                setForeground(selected ? DarkTheme.TEXT : DarkTheme.MUTED);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                return this;
            }
        };
    }

    public static JComponent pillBadge(String text, Color fg, Color bg) {
        var badge = new PillLabel(text, fg, bg);
        return badge;
    }

    public static final class PillLabel extends JLabel {
        private Color pillBackground;

        public PillLabel(String text, Color fg, Color bg) {
            super(text, SwingConstants.CENTER);
            this.pillBackground = bg;
            setForeground(fg);
            setFont(getFont().deriveFont(Font.BOLD, 11.5f));
            setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
            setOpaque(false);
            putClientProperty("html.disable", Boolean.TRUE);
        }

        public void setColors(Color fg, Color bg) {
            setForeground(fg);
            this.pillBackground = bg;
            repaint();
        }

        @Override protected void paintComponent(Graphics raw) {
            if (pillBackground != null && !getText().isBlank()) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(pillBackground);
                    int arc = Math.min(getHeight(), 18);
                    g.fill(new RoundRectangle2D.Float(0, 1, getWidth(), Math.max(0, getHeight() - 2), arc, arc));
                } finally {
                    g.dispose();
                }
            }
            super.paintComponent(raw);
        }
    }
}
