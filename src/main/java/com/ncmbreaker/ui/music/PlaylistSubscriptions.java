package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.audio.*;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.download.DownloadManager.*;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.*;
import com.ncmbreaker.netease.music.MusicService;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

final class PlaylistSubscriptions extends AbstractTableModel {
    private final DownloadManager manager;
    private final Consumer<String> status;
    private final Map<Long, String> messages = new HashMap<>();
    private List<Subscription> rows = List.of();
    private LoginSession session;
    private SwingWorker<Void, Update> worker;

    PlaylistSubscriptions(DownloadManager manager, Consumer<String> status) {
        this.manager = manager;
        this.status = status;
    }

    void session(LoginSession current) {
        if (worker != null) worker.cancel(true);
        worker = null;
        session = current;
        messages.clear();
        refresh();
        if (session != null && !rows.isEmpty()) sync(rows, false);
    }

    boolean busy() { return worker != null; }

    private void refresh() {
        rows = session == null ? List.of() : manager.subscriptions();
        fireTableDataChanged();
    }

    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return 5; }
    @Override public String getColumnName(int col) {
        return new String[]{"歌单", "下载音质", "启动时", "同步状态", "保存目录"}[col];
    }
    @Override public Object getValueAt(int row, int col) {
        var item = rows.get(row);
        return switch (col) {
            case 0 -> item.name();
            case 1 -> item.quality();
            case 2 -> item.automatic() ? "自动同步" : "仅检查";
            case 3 -> messages.getOrDefault(item.playlistId(), "待检查");
            default -> item.directory();
        };
    }

    static boolean configure(Component owner, DownloadManager manager, Subscription value) {
        var old = manager.subscriptions().stream().filter(s -> s.playlistId() == value.playlistId()).findFirst().orElse(null);
        var auto = new JCheckBox("登录后自动同步新增和缺失的歌曲", old != null && old.automatic());
        var upgrade = new JCheckBox("同步时升级至所选音质", old != null && old.upgrade());
        var info = new JTextArea(value.name() + "  ·  " + value.quality() + "\n" + value.directory()
                + "\n订阅整个歌单，更新 M3U8 列表，保留本地文件。");
        info.setEditable(false);
        info.setOpaque(false);
        info.setLineWrap(true);
        info.setColumns(36);
        if (JOptionPane.showConfirmDialog(owner, new Object[]{info, auto, upgrade},
                old == null ? "订阅歌单" : "更新订阅设置", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return false;
        if (!manager.subscribe(value.mode(auto.isSelected(), upgrade.isSelected()), false)) {
            JOptionPane.showMessageDialog(owner, "无法保存订阅，请检查登录状态和下载记录");
            return false;
        }
        return true;
    }

    JDialog dialog(Window owner) {
        refresh();
        var dialog = new JDialog(owner, "我的订阅", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var body = new JPanel(new BorderLayout(0, 12));
        body.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        var hint = new JLabel("在「批量下载」中选择音质和目录，点击「订阅歌单」添加或更新订阅");
        hint.setForeground(DarkTheme.MUTED);
        body.add(hint, BorderLayout.NORTH);
        var table = new JTable(this);
        UiStyle.table(table, 40);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setName("subscriptions.table");
        table.getColumnModel().getColumn(3).setPreferredWidth(200);
        body.add(UiStyle.scrollPane(table), BorderLayout.CENTER);
        var bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        var remove = UiStyle.button("取消订阅");
        var edit = UiStyle.button("订阅设置");
        var selected = UiStyle.button("同步所选");
        var all = UiStyle.primaryButton("全部同步");
        remove.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0 && manager.subscribe(rows.get(row), true)) refresh();
        });
        edit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0 && configure(dialog, manager, rows.get(row))) refresh();
        });
        selected.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0) sync(List.of(rows.get(row)), true);
        });
        all.addActionListener(e -> sync(rows, true));
        Runnable buttons = () -> {
            boolean enabled = !busy() && table.getSelectedRow() >= 0;
            for (var button : List.of(remove, edit, selected)) button.setEnabled(enabled);
            all.setEnabled(!busy() && !rows.isEmpty());
        };
        var listener = (javax.swing.event.TableModelListener) e -> buttons.run();
        addTableModelListener(listener);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { removeTableModelListener(listener); removeTableModelListener(table); }
        });
        table.getSelectionModel().addListSelectionListener(e -> buttons.run());
        for (var button : List.of(remove, edit, selected, all)) bar.add(button);
        buttons.run();
        body.add(bar, BorderLayout.SOUTH);
        dialog.setContentPane(body);
        dialog.setSize(860, 440);
        dialog.setLocationRelativeTo(owner);
        return dialog;
    }

    private record Update(Subscription sub, String message) { }

    private void sync(List<Subscription> list, boolean manual) {
        if (session == null || busy()) return;
        var current = session;
        list.forEach(s -> messages.put(s.playlistId(), "正在检查…"));
        worker = new SwingWorker<>() {
            @Override protected Void doInBackground() {
                for (var sub : list) {
                    if (isCancelled()) break;
                    try { publish(new Update(sub, check(current, sub, manual || sub.automatic()))); }
                    catch (Exception e) { publish(new Update(sub, MusicException.describe(e))); }
                }
                return null;
            }
            @Override protected void process(List<Update> updates) {
                if (isCancelled() || session != current) return;
                for (var update : updates) messages.put(update.sub().playlistId(), update.message());
                fireTableRowsUpdated(0, rows.size() - 1);
            }
            @Override protected void done() {
                if (worker != this) return;
                worker = null;
                fireTableDataChanged();
                long changes = list.stream().map(s -> messages.get(s.playlistId()))
                        .filter(m -> m != null && m.startsWith("待")).count();
                status.accept("已检查 " + list.size() + " 个订阅歌单" + (changes > 0 ? "，" + changes + " 个待同步" : ""));
            }
        };
        worker.execute();
        fireTableDataChanged();
    }

    private String check(LoginSession current, Subscription sub, boolean download) throws Exception {
        var service = new MusicService(current);
        var playlist = service.playlist(sub.playlistId(), ignored -> { });
        if (playlist.songs().size() < playlist.expectedCount()) return "歌单未读取完整，请重试";
        var src = Source.forPlaylist(playlist);
        var comparison = manager.compare(src.songs(), sub.quality(), sub.directory(), src, sub.accountId());
        var candidates = comparison.items().stream().filter(i -> i.difference() == Difference.OTHER_QUALITY
                && i.file().quality().below(sub.quality())).map(i -> i.song().id()).toList();
        var qualities = sub.upgrade() && !candidates.isEmpty() ? service.qualities(candidates) : Map.<Long, List<QualityOption>>of();
        var add = new ArrayList<Song>();
        var keep = new HashMap<Long, AudioResult>();
        int upgrades = 0, modified = 0;
        for (var item : comparison.items()) {
            long id = item.song().id();
            switch (item.difference()) {
                case NEW, MISSING -> add.add(item.song());
                case MODIFIED -> modified++;
                case PRESENT -> keep.put(id, item.file().result());
                case OTHER_QUALITY -> {
                    if (qualities.getOrDefault(id, List.of()).stream().anyMatch(q -> q.quality() == sub.quality())) {
                        add.add(item.song());
                        upgrades++;
                    } else keep.put(id, item.file().result());
                }
            }
        }
        String summary = "待补 " + (add.size() - upgrades) + " 首，升级 " + upgrades + " 首";
        if (!comparison.removed().isEmpty()) summary += "，移出 " + comparison.removed().size() + " 首";
        if (modified > 0) summary += "，已修改 " + modified + " 首";
        if (src.songs().isEmpty()) return "歌单为空，已保留本地文件";
        if (add.isEmpty() && modified == 0) {
            if (manager.upToDate(sub, src, keep)) return "已是最新";
            if (!download) return "待更新播放列表";
        }
        if (!download) return summary;
        if (add.isEmpty() && modified > 0) return summary;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        var destination = new Destination(sub.directory(), sub.options().layout() == ProcessingOptions.Layout.PLAYLIST, sub.directory());
        var batch = new Batch(current, src, src, destination, sub.options(), src.songs(), Map.of(),
                new AudioProcessingService(current), sub.fallback(), sub.floor());
        batch.existing.putAll(keep);
        if (!manager.synchronize(sub, batch, add)) return "未加入队列，请检查下载任务";
        return "已加入 " + batch.tasks.size() + " 首，复用 " + keep.size() + " 首";
    }
}
