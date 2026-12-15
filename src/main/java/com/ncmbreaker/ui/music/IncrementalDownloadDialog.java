package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.audio.AudioResult;
import com.ncmbreaker.download.DownloadManager.*;
import com.ncmbreaker.netease.music.MusicModels.Song;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

final class IncrementalDownloadDialog extends JDialog {
    record Selection(List<Song> songs, Map<Long, AudioResult> existing) { }
    private Selection selection;

    IncrementalDownloadDialog(Window owner, Comparison comparison, DownloadSizePreview sizes) {
        this(owner, comparison, sizes::sizes, sizes);
    }

    IncrementalDownloadDialog(Window owner, Comparison comparison, Map<Long, Long> sizes) {
        this(owner, comparison, () -> sizes, null);
    }

    private IncrementalDownloadDialog(Window owner, Comparison comparison, Supplier<Map<Long, Long>> sizes, DownloadSizePreview liveSizes) {
        super(owner, "下载差异对比", ModalityType.APPLICATION_MODAL);
        var items = comparison.items();
        var checked = new boolean[items.size()];
        var summary = new JLabel();
        var size = new JLabel();
        size.setName("incremental.totalSize");
        size.setForeground(DarkTheme.MUTED);

        var model = new AbstractTableModel() {
            private final String[] columns = {"", "歌曲", "歌手", "本地状态", "已有音质"};
            @Override public int getRowCount() { return items.size(); }
            @Override public int getColumnCount() { return columns.length; }
            @Override public String getColumnName(int column) { return columns[column]; }
            @Override public Class<?> getColumnClass(int column) { return column == 0 ? Boolean.class : String.class; }
            @Override public boolean isCellEditable(int row, int column) { return column == 0; }
            @Override public Object getValueAt(int row, int column) {
                var item = items.get(row);
                return switch (column) {
                    case 0 -> checked[row];
                    case 1 -> item.song().title();
                    case 2 -> item.song().artistText();
                    case 3 -> item.difference().toString();
                    default -> item.file() == null ? "—" : item.file().quality().toString();
                };
            }
            @Override public void setValueAt(Object value, int row, int column) {
                if (column == 0 && value instanceof Boolean selected) {
                    checked[row] = selected;
                    fireTableCellUpdated(row, column);
                }
            }
        };

        var root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DarkTheme.WINDOW);
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

        var top = new JPanel(new BorderLayout(12, 6));
        top.setOpaque(false);
        var presets = new JComboBox<>(new String[]{"只补缺失文件", "补齐所选音质", "选择全部歌曲", "取消全部选择"});
        presets.setName("incremental.mode");
        UiStyle.comboBox(presets);
        presets.setPreferredSize(new Dimension(168, 34));
        Runnable apply = () -> {
            for (int i = 0; i < items.size(); i++) {
                var difference = items.get(i).difference();
                checked[i] = switch (presets.getSelectedIndex()) {
                    case 0 -> difference == Difference.NEW || difference == Difference.MISSING;
                    case 1 -> difference != Difference.PRESENT;
                    case 2 -> true;
                    default -> false;
                };
            }
            model.fireTableDataChanged();
        };
        presets.addActionListener(event -> apply.run());
        top.add(presets, BorderLayout.WEST);
        summary.setForeground(DarkTheme.MUTED);
        top.add(summary, BorderLayout.CENTER);
        top.add(size, BorderLayout.EAST);
        root.add(top, BorderLayout.NORTH);

        var table = new JTable(model);
        UiStyle.table(table, 42);
        table.setName("incremental.table");
        int[] widths = {44, 210, 150, 126, 92};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(0).setMaxWidth(44);
        UiStyle.installHeaderCheckBox(table, 0,
                () -> {
                    for (boolean b : checked) if (!b) return false;
                    return checked.length > 0;
                },
                () -> !items.isEmpty(),
                () -> {
                    boolean selectAll = false;
                    for (boolean b : checked) if (!b) { selectAll = true; break; }
                    for (int i = 0; i < checked.length; i++) checked[i] = selectAll;
                    model.fireTableDataChanged();
                });

        var details = new JTextArea(2, 40);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setFont(UIManager.getFont("Label.font").deriveFont(12f));
        details.setForeground(DarkTheme.MUTED);
        details.setOpaque(false);
        details.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        table.getSelectionModel().addListSelectionListener(event -> {
            int row = table.getSelectedRow();
            if (row < 0) return;
            var item = items.get(row);
            details.setText(item.song().title() + " · " + item.song().artistText() + "\n"
                    + (item.file() == null ? "本地尚无下载记录" : item.file().result().file().toString()));
            details.setCaretPosition(0);
        });

        var tableCard = UiStyle.card(new BorderLayout());
        var scroll = UiStyle.scrollPane(table);
        scroll.getViewport().setBackground(DarkTheme.SURFACE);
        tableCard.add(scroll, BorderLayout.CENTER);
        var detailsWrap = new JPanel(new BorderLayout());
        detailsWrap.setOpaque(false);
        detailsWrap.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE));
        detailsWrap.add(details, BorderLayout.CENTER);
        tableCard.add(detailsWrap, BorderLayout.SOUTH);

        if (!items.isEmpty()) table.setRowSelectionInterval(0, 0);
        if (!comparison.removed().isEmpty()) {
            var tabs = new JTabbedPane();
            tabs.addTab("当前歌曲 (" + items.size() + ")", tableCard);
            var removed = new JList<>(comparison.removed().stream()
                    .map(song -> song.title() + " · " + song.artistText()).toArray(String[]::new));
            removed.setFixedCellHeight(36);
            removed.setBackground(DarkTheme.SURFACE);
            var panel = UiStyle.card(new BorderLayout(0, 8));
            panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            var retainedHint = new JLabel("以下歌曲已从原歌单移出，本地文件将予以保留：");
            retainedHint.setForeground(DarkTheme.MUTED);
            panel.add(retainedHint, BorderLayout.NORTH);
            panel.add(UiStyle.scrollPane(removed), BorderLayout.CENTER);
            tabs.addTab("已移出歌单 (" + comparison.removed().size() + ")", panel);
            root.add(tabs, BorderLayout.CENTER);
        } else {
            root.add(tableCard, BorderLayout.CENTER);
        }

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        var cancel = UiStyle.button("返回设置");
        cancel.addActionListener(event -> dispose());
        var download = UiStyle.primaryButton("下载所选", UiIcons.download());
        download.setName("incremental.start");
        download.addActionListener(event -> {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            var songs = new ArrayList<Song>();
            var existing = new HashMap<Long, AudioResult>();
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (checked[i]) songs.add(item.song());
                else if (item.difference() == Difference.PRESENT && item.file() != null) {
                    existing.put(item.song().id(), item.file().result());
                }
            }
            selection = new Selection(List.copyOf(songs), Map.copyOf(existing));
            dispose();
        });

        Runnable updateSize = () -> {
            var selectedSongs = new ArrayList<Song>();
            for (int i = 0; i < items.size(); i++) if (checked[i]) selectedSongs.add(items.get(i).song());
            var known = sizes.get();
            long reused = 0;
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (!checked[i] && item.difference() == Difference.PRESENT && item.file() != null)
                    reused += known.getOrDefault(item.song().id(), item.file().bytes());
            }
            size.setText("预计下载：" + DownloadSizePreview.summary(selectedSongs, known)
                    + (reused > 0 ? "  ·  预计节省 " + FileSize.format(reused) : ""));
            size.setToolTipText(size.getText());
        };
        model.addTableModelListener(event -> {
            int count = 0;
            for (boolean value : checked) if (value) count++;
            long existing = items.stream().filter(item -> item.difference() == Difference.PRESENT).count();
            summary.setText("已选 " + count + " / " + items.size() + " 首（已有匹配音质 " + existing + " 首）");
            download.setText(count == 0 ? "使用已有文件" : "下载所选 (" + count + ")");
            download.setEnabled(count > 0 || existing > 0);
            table.getTableHeader().repaint();
            updateSize.run();
        });
        if (liveSizes != null) {
            liveSizes.addChangeListener(updateSize);
            addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) { liveSizes.removeChangeListener(updateSize); }
            });
        }
        apply.run();
        actions.add(cancel);
        actions.add(download);
        root.add(actions, BorderLayout.SOUTH);

        setContentPane(root);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getRootPane().setDefaultButton(download);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(640, 420));
        setSize(880, 540);
        setLocationRelativeTo(owner);
    }

    Selection selection() { return selection; }
}
