package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.audio.*;
import com.ncmbreaker.audio.LibraryCheck.*;
import com.ncmbreaker.download.DownloadCancellation;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.SearchType;
import com.ncmbreaker.netease.music.MusicService;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

final class LibraryDialog extends JDialog {
    private final LoginSession session;
    private final DownloadManager manager;
    private final JLabel folder = new JLabel();
    private final JLabel status = new JLabel("选择音乐目录，检查歌曲信息、封面、歌词和重复文件");
    private final JComboBox<Object> filter = new JComboBox<>();
    private final JButton scan = UiStyle.button("开始检查");
    private final JCheckBox checkLinks = new JCheckBox("检查网易云关联");
    private final JButton browse = UiStyle.button("选择目录");
    private final JButton match = UiStyle.button("匹配歌曲");
    private final JButton repair = UiStyle.primaryButton("修复所选");
    private final JButton all = UiStyle.button("批量修复");
    private final List<Item> items = new ArrayList<>();
    private List<Item> visible = List.of();
    private final JTable table = new JTable(new AbstractTableModel() {
        @Override public int getRowCount() { return visible.size(); }
        @Override public int getColumnCount() { return 4; }
        @Override public String getColumnName(int col) { return new String[]{"文件", "音频", "检查结果", "匹配与修复"}[col]; }
        @Override public Object getValueAt(int row, int col) {
            var item = visible.get(row);
            return switch (col) {
                case 0 -> item.path.getFileName();
                case 1 -> item.encoding;
                case 2 -> item.issues.isEmpty() ? "正常" : String.join("、", item.issues.stream().map(i ->
                        i == Issue.DUPLICATE ? "重复组 " + item.duplicate : i.toString()).toList());
                default -> !item.note.isBlank() ? item.note : item.metadata == null ? "未匹配" : item.metadata.title();
            };
        }
    });
    private Path directory;
    private SwingWorker<?, ?> worker;
    private DownloadCancellation cancel;

    LibraryDialog(Window owner, Path initial, DownloadManager manager, LoginSession session) {
        super(owner, "曲库体检", ModalityType.APPLICATION_MODAL);
        this.session = session;
        this.manager = manager;
        directory = initial;
        folder.setText(directory.toString());
        folder.putClientProperty("html.disable", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                if (worker != null) { cancel.cancel(); worker.cancel(true); }
            }
        });
        var root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        var bar = new JPanel(new BorderLayout(10, 0));
        bar.add(folder, BorderLayout.CENTER);
        var controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        checkLinks.setToolTipText("读取 MP3 和 FLAC 的网易云关联信息。补写前需确认匹配的歌曲和修复项目");
        controls.add(checkLinks);
        controls.add(browse);
        controls.add(scan);
        filter.addItem("全部文件");
        for (var issue : Issue.values())
            if (issue != Issue.NETEASE_LINK && issue != Issue.LINK_CONFLICT) filter.addItem(issue);
        UiStyle.comboBox(filter);
        controls.add(filter);
        bar.add(controls, BorderLayout.EAST);
        root.add(bar, BorderLayout.NORTH);
        var card = UiStyle.card(new BorderLayout());
        UiStyle.table(table, 42);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setName("library.check");
        int[] widths = {260, 142, 270, 188};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        card.add(UiStyle.scrollPane(table), BorderLayout.CENTER);
        var detail = new JLabel(" ");
        detail.setForeground(DarkTheme.MUTED);
        detail.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        detail.putClientProperty("html.disable", true);
        card.add(detail, BorderLayout.SOUTH);
        table.getSelectionModel().addListSelectionListener(e -> {
            var row = table.getSelectedRow();
            detail.setText(row >= 0 && row < visible.size() ? visible.get(row).path.toString() : " ");
            detail.setToolTipText(detail.getText());
            buttons();
        });
        root.add(card, BorderLayout.CENTER);
        var bottom = new JPanel(new BorderLayout());
        status.setForeground(DarkTheme.MUTED);
        status.putClientProperty("html.disable", true);
        bottom.add(status, BorderLayout.CENTER);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(match);
        actions.add(all);
        actions.add(repair);
        bottom.add(actions, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);
        filter.addActionListener(e -> refresh());
        checkLinks.addActionListener(e -> {
            items.clear();
            if (checkLinks.isSelected()) {
                filter.addItem(Issue.NETEASE_LINK);
                filter.addItem(Issue.LINK_CONFLICT);
            } else {
                filter.removeItem(Issue.NETEASE_LINK);
                filter.removeItem(Issue.LINK_CONFLICT);
            }
            refresh();
            status.setText("点击「开始检查」以应用新的检查范围");
        });
        browse.addActionListener(e -> {
            var chooser = new JFileChooser(directory.toFile());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                directory = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
                folder.setText(directory.toString());
                items.clear();
                refresh();
            }
        });
        scan.addActionListener(e -> scan());
        match.addActionListener(e -> match(visible.get(table.getSelectedRow())));
        repair.addActionListener(e -> repair(Arrays.stream(table.getSelectedRows()).mapToObj(visible::get).toList()));
        all.addActionListener(e -> repair(visible));
        setContentPane(root);
        setSize(960, 550);
        setLocationRelativeTo(owner);
        buttons();
    }

    private void buttons() {
        boolean idle = worker == null;
        int count = table.getSelectedRowCount();
        browse.setEnabled(idle);
        checkLinks.setEnabled(idle);
        scan.setEnabled(idle);
        filter.setEnabled(idle);
        match.setEnabled(idle && count == 1 && session != null);
        repair.setEnabled(idle && count > 0 && session != null);
        all.setEnabled(idle && session != null && visible.stream().anyMatch(Item::repairable));
    }

    private void refresh() {
        var choice = filter.getSelectedItem();
        visible = items.stream().filter(i -> !(choice instanceof Issue issue) || i.issues.contains(issue)).toList();
        ((AbstractTableModel) table.getModel()).fireTableDataChanged();
        status.setText("共 " + items.size() + " 首  ·  " + FileSize.format(items.stream().mapToLong(i -> i.size).sum())
                + "  ·  显示 " + visible.size() + " 首" + (session == null ? "  ·  登录后可修复" : ""));
        buttons();
    }

    private <T> void run(String message, java.util.concurrent.Callable<T> job, Consumer<T> success) {
        cancel = new DownloadCancellation();
        status.setText(message);
        worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return job.call(); }
            @Override protected void done() {
                worker = null;
                if (!isDisplayable()) return;
                try { success.accept(get()); }
                catch (Exception ex) { status.setText(MusicException.describe(ex)); }
                buttons();
            }
        };
        buttons();
        worker.execute();
    }

    private void scan() {
        boolean links = checkLinks.isSelected();
        run("正在检查曲库…", () -> LibraryCheck.scan(directory, manager.library(), links, cancel,
                n -> SwingUtilities.invokeLater(() -> status.setText("已检查 " + n + " 首，正在比对文件…"))), result -> {
            items.clear();
            items.addAll(result);
            refresh();
        });
    }

    private void match(Item item) {
        String query = JOptionPane.showInputDialog(this, "输入歌曲或歌手名称",
                item.title.isBlank() ? item.path.getFileName().toString() : item.title + " " + item.artist);
        if (query == null || query.isBlank()) return;
        run("正在搜索歌曲…", () -> new MusicService(session).search(query.strip(), SearchType.SONG, 0).songs(), songs -> {
            if (songs.isEmpty()) { status.setText("没有找到匹配的歌曲"); return; }
            String[] choices = songs.stream().map(song -> song.artistText() + " - " + song.title()
                    + "  ·  " + song.album() + "  #" + song.id()).toArray(String[]::new);
            var selected = JOptionPane.showInputDialog(this, "确认匹配的歌曲", "匹配歌曲", JOptionPane.PLAIN_MESSAGE,
                    null, choices, choices[0]);
            if (selected != null) {
                item.metadata = TrackMetadata.fromSong(songs.get(Arrays.asList(choices).indexOf(selected)));
                item.note = "";
                table.repaint();
            }
            status.setText(selected == null ? "已取消匹配" : "已匹配，点击「修复所选」补全资料");
        });
    }

    private void repair(List<Item> selection) {
        var fields = new LinkedHashMap<Issue, JCheckBox>();
        var targets = selection.stream().filter(Item::repairable).toList();
        if (targets.isEmpty()) { status.setText("请先匹配需要补全的歌曲"); return; }
        for (var issue : List.of(Issue.TAGS, Issue.COVER, Issue.LYRICS, Issue.NETEASE_LINK)) {
            if (targets.stream().anyMatch(item -> item.issues.contains(issue)))
                fields.put(issue, new JCheckBox(issue.toString().replace("缺少", "补全"), issue != Issue.NETEASE_LINK));
        }
        if (JOptionPane.showOptionDialog(this, new Object[]{"仅补全 " + targets.size() + " 首已匹配歌曲的缺失内容，保留已有标签。",
                fields.values().toArray()}, "修复歌曲", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"开始修复", "取消"}, "开始修复") != 0) return;
        fields.values().removeIf(box -> !box.isSelected());
        if (fields.isEmpty()) {
            status.setText("未选择修复项目，文件未修改");
            return;
        }
        var service = new AudioProcessingService(session);
        run("正在修复歌曲…", () -> {
            var results = new HashMap<Item, Item>();
            var errors = new HashMap<Item, String>();
            for (var item : targets) {
                cancel.check();
                if (Collections.disjoint(item.issues, fields.keySet())) continue;
                try { results.put(item, LibraryCheck.repair(item, fields.keySet(), service, manager, cancel)); }
                catch (Exception e) { errors.put(item, MusicException.describe(e)); }
            }
            return (Runnable) () -> {
                items.replaceAll(i -> results.getOrDefault(i, i));
                errors.forEach((i, error) -> i.note = error);
                refresh();
                status.setText("已处理 " + results.size() + " 首，失败 " + errors.size() + " 首，请查看修复结果");
            };
        }, Runnable::run);
    }
}
