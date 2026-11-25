package com.ncmbreaker.ui.music;

import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.Component;
import java.awt.GridBagLayout;
import java.util.function.IntConsumer;

final class RowAction extends AbstractCellEditor implements TableCellRenderer, TableCellEditor {
    private final JPanel rendererWrap = new JPanel(new GridBagLayout());
    private final JPanel editorWrap = new JPanel(new GridBagLayout());
    private final JButton renderer;
    private final JButton editor;
    private int modelRow;

    RowAction(IntConsumer action) {
        this(action, UiIcons.download(), "选择音质并下载");
    }

    RowAction(IntConsumer action, Icon icon, String tooltip) {
        renderer = UiStyle.iconButton(icon, tooltip);
        editor = UiStyle.iconButton(icon, tooltip);
        rendererWrap.setBorder(BorderFactory.createEmptyBorder());
        editorWrap.setBorder(BorderFactory.createEmptyBorder());
        rendererWrap.add(renderer);
        editorWrap.add(editor);
        editor.addActionListener(event -> {
            int row = modelRow;
            fireEditingStopped();
            action.accept(row);
        });
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused, int row, int column) {
        renderer.setEnabled(table.isEnabled());
        rendererWrap.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
        return rendererWrap;
    }

    @Override
    public Component getTableCellEditorComponent(JTable table, Object value, boolean selected, int row, int column) {
        modelRow = table.convertRowIndexToModel(row);
        editor.setEnabled(table.isEnabled());
        editorWrap.setBackground(table.getSelectionBackground());
        return editorWrap;
    }

    @Override
    public Object getCellEditorValue() {
        return "";
    }
}
