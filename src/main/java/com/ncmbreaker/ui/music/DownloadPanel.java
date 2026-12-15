package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.download.DownloadManager.*;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class DownloadPanel extends JPanel {
    private final DownloadQueue queue;
    private final JTable table;
    private final JComboBox<String> stateFilter = new JComboBox<>(new String[]{
            "全部状态", "进行中", "等待中", "已暂停", "失败", "已完成", "已跳过", "已取消", "有提示"
    });
    private final JTextField search = UiStyle.searchField("搜索歌曲、歌手、来源或状态…");
    private final JButton cancel = UiStyle.button("取消所选");
    private final JButton retry = UiStyle.button("重试所选");
    private final JButton resume = UiStyle.primaryButton("继续所选");
    private final JButton pause = UiStyle.button("暂停队列");
    private final JButton more = UiStyle.button("更多", UiIcons.more());
    private final JButton recovery = UiStyle.button("继续上次任务", UiIcons.refresh());
    private final JLabel summary = new JLabel("暂无下载任务");
    private final JLabel status = new JLabel(" ");
    private final JLabel warning = new JLabel("");
    private final JPanel warningBanner = new JPanel(new BorderLayout());
    private final JLabel speed = new JLabel("0 B/s", UiIcons.download(), SwingConstants.LEFT);
    private final JLabel volume = new JLabel();
    private final Sparkline chart = new Sparkline();
    private final Timer meter = new Timer(500, event -> sample());
    private final Supplier<Path> defaultDirectory;
    private final Consumer<Task> chooseQuality;
    static final Long[] LIMITS = {0L, 512L, 1024L, 2048L, 5120L, 10240L, -1L};
    private final JComboBox<Long> limits = new JComboBox<>(LIMITS);
    private final JButton background = UiStyle.button("后台下载");
    private String startTime;
    private boolean signedIn;
    private boolean closed;

    DownloadPanel(DownloadQueue queue, Consumer<Task> chooseQuality, Supplier<Path> defaultDirectory) {
        super(new BorderLayout());
        this.queue = queue;
        this.chooseQuality = chooseQuality;
        this.defaultDirectory = defaultDirectory;
        setBackground(DarkTheme.WINDOW);

        table = new JTable(queue);
        var centerWrap = new JPanel(new BorderLayout());
        centerWrap.setBackground(DarkTheme.WINDOW);
        centerWrap.setBorder(BorderFactory.createEmptyBorder(16, 20, 0, 20));

        var workspaceCard = UiStyle.card(new BorderLayout());

        var topBar = new JPanel(new BorderLayout(12, 8));
        topBar.setOpaque(false);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)
        ));

        var controlRow = new JPanel(new BorderLayout(12, 0));
        controlRow.setOpaque(false);

        var filterLeft = new JPanel(new BorderLayout(8, 0));
        filterLeft.setOpaque(false);
        UiStyle.comboBox(stateFilter);
        stateFilter.setPreferredSize(new Dimension(122, 34));
        stateFilter.setName("downloads.filter");
        stateFilter.addActionListener(event -> filter());
        filterLeft.add(stateFilter, BorderLayout.WEST);

        search.setName("downloads.search");
        search.setPreferredSize(new Dimension(280, 34));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { filter(); }
            @Override public void removeUpdate(DocumentEvent event) { filter(); }
            @Override public void changedUpdate(DocumentEvent event) { filter(); }
        });
        filterLeft.add(search, BorderLayout.CENTER);
        controlRow.add(filterLeft, BorderLayout.CENTER);

        var scheduling = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        scheduling.setOpaque(false);
        var concLabel = new JLabel("并发数");
        concLabel.setForeground(DarkTheme.MUTED);
        scheduling.add(concLabel);
        var concurrency = new JSpinner(new SpinnerNumberModel(queue.manager.concurrency(), 1, 6, 1));
        concurrency.setName("downloads.concurrency");
        concurrency.setPreferredSize(new Dimension(64, 34));
        concurrency.addChangeListener(event -> queue.manager.setConcurrency((Integer) concurrency.getValue()));
        scheduling.add(concurrency);
        var limitLabel = new JLabel("限速");
        limitLabel.setForeground(DarkTheme.MUTED);
        scheduling.add(limitLabel);
        scheduling.add(limitSelector());

        pause.setPreferredSize(new Dimension(92, 34));
        pause.addActionListener(event -> togglePause());
        scheduling.add(pause);

        recovery.setName("downloads.recovery");
        recovery.setPreferredSize(new Dimension(132, 34));
        recovery.addActionListener(event -> new RecoveryDialog(SwingUtilities.getWindowAncestor(this), queue.manager).setVisible(true));
        scheduling.add(recovery);
        controlRow.add(scheduling, BorderLayout.EAST);
        topBar.add(controlRow, BorderLayout.NORTH);

        var transfer = new JPanel(new BorderLayout(12, 0));
        transfer.setOpaque(false);
        var rates = new JPanel(new BorderLayout(12, 0));
        rates.setOpaque(false);
        speed.setName("downloads.speed");
        speed.setFont(speed.getFont().deriveFont(Font.BOLD, 14f));
        speed.setPreferredSize(new Dimension(115, 32));
        rates.add(speed, BorderLayout.WEST);
        rates.add(chart, BorderLayout.CENTER);
        transfer.add(rates, BorderLayout.WEST);
        volume.setName("downloads.volume");
        volume.setForeground(DarkTheme.MUTED);
        transfer.add(volume, BorderLayout.CENTER);
        var songs = new JToggleButton("按歌曲", true);
        var batches = new JToggleButton("按批次");
        batches.setName("downloads.byBatch");
        songs.addActionListener(event -> queue.group(false));
        batches.addActionListener(event -> queue.group(true));
        transfer.add(UiStyle.segmentedGroup(songs, batches), BorderLayout.EAST);
        topBar.add(transfer, BorderLayout.CENTER);

        var infoRow = new JPanel(new BorderLayout(12, 0));
        infoRow.setOpaque(false);
        summary.setForeground(DarkTheme.MUTED);
        summary.setFont(summary.getFont().deriveFont(12.5f));
        infoRow.add(summary, BorderLayout.CENTER);

        warning.setForeground(DarkTheme.WARNING);
        warning.setFont(warning.getFont().deriveFont(12.5f));
        warning.putClientProperty("html.disable", true);
        warningBanner.setOpaque(false);
        warningBanner.add(warning, BorderLayout.EAST);
        warningBanner.setVisible(false);
        infoRow.add(warningBanner, BorderLayout.EAST);
        topBar.add(infoRow, BorderLayout.SOUTH);

        workspaceCard.add(topBar, BorderLayout.NORTH);

        UiStyle.table(table, 46);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setName("downloads.table");
        int[] widths = {220, 122, 142, 156, 105, 235};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var titleRenderer = UiStyle.textRenderer();
        table.getColumnModel().getColumn(0).setCellRenderer((view, value, selected, focus, row, col) -> {
            var label = (JLabel) titleRenderer.getTableCellRendererComponent(view, value, selected, focus, row, col);
            var header = queue.header(row);
            label.setIcon(header == null ? null : queue.expanded(header) ? UiIcons.chevronDown() : UiIcons.chevronRight());
            label.setFont(view.getFont().deriveFont(header == null ? Font.PLAIN : Font.BOLD));
            if (header == null && queue.grouped() && queue.task(row).batch != null) {
                label.setBorder(BorderFactory.createEmptyBorder(0, 32, 0, 8));
            }
            label.setToolTipText(String.valueOf(value));
            return label;
        });
        table.getColumnModel().getColumn(1).setCellRenderer(new QualityCellRenderer());
        table.getColumnModel().getColumn(3).setCellRenderer(new ProgressCellRenderer());
        table.getColumnModel().getColumn(5).setCellRenderer(new TaskStateRenderer());

        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateActions();
        });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (row < 0 || !SwingUtilities.isLeftMouseButton(event)) return;
                var batch = queue.header(row);
                if (batch != null) {
                    if (event.getClickCount() == 1 && table.columnAtPoint(event.getPoint()) == 0) queue.toggle(batch);
                    else if (event.getClickCount() == 2 && table.columnAtPoint(event.getPoint()) != 0) details();
                } else if (event.getClickCount() == 2) details();
            }
            @Override public void mousePressed(MouseEvent event) { popup(event); }
            @Override public void mouseReleased(MouseEvent event) { popup(event); }
            private void popup(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (!event.isPopupTrigger() || row < 0) return;
                if (!table.isRowSelected(row)) table.setRowSelectionInterval(row, row);
                menu().show(table, event.getX(), event.getY());
            }
        });

        var scroll = UiStyle.scrollPane(table);
        scroll.getViewport().setBackground(DarkTheme.SURFACE);
        workspaceCard.add(scroll, BorderLayout.CENTER);
        centerWrap.add(workspaceCard, BorderLayout.CENTER);
        add(centerWrap, BorderLayout.CENTER);

        var footer = new JPanel(new BorderLayout(16, 0));
        footer.setBackground(DarkTheme.CHROME);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 20, 10, 20)
        ));

        var actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        resume.setName("downloads.resume");
        retry.setName("downloads.retry");
        resume.addActionListener(event -> queue.manager.resume(selected()));
        retry.addActionListener(event -> queue.manager.retry(selectedHeader() == null ? selected() :
                selected().stream().filter(task -> task.state == State.FAILED).toList()));
        cancel.addActionListener(event -> queue.manager.cancel(selected()));

        var folder = UiStyle.button("打开目录", UiIcons.folder());
        folder.setToolTipText("打开所选文件所在目录");
        folder.addActionListener(event -> openDirectory());

        more.setHorizontalTextPosition(SwingConstants.LEFT);
        more.addActionListener(event -> showMore());
        actions.add(resume);
        actions.add(retry);
        actions.add(cancel);
        actions.add(folder);
        actions.add(more);
        actions.add(background);
        footer.add(actions, BorderLayout.WEST);

        status.setForeground(DarkTheme.MUTED);
        status.setHorizontalAlignment(SwingConstants.RIGHT);
        status.putClientProperty("html.disable", true);
        footer.add(status, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);

        queue.addTableModelListener(event -> SwingUtilities.invokeLater(() -> {
            if (closed) return;
            updateActions();
        }));
        updateActions();
    }

    void bind(DownloadBackground control) {
        background.setName("downloads.background");
        background.addActionListener(e -> control.configure());
    }

    void schedule(String time) {
        startTime = time;
        queue.manager.schedule(time != null);
    }

    boolean scheduled() { return queue.manager.scheduled(); }

    void togglePause() {
        startTime = null;
        queue.manager.setPaused(!queue.manager.paused());
    }

    void selectLimit(long kb) { limits.setSelectedItem(kb); }
    static String limitText(long kb) {
        return kb == 0 ? "不限速" : kb < 0 ? "自定义…" : kb % 1024 == 0 ? kb / 1024 + " MB/s" : kb + " KB/s";
    }

    void setSignedIn(boolean value) { signedIn = value; updateActions(); }
    void close() { closed = true; meter.stop(); }

    private List<Task> selected() {
        return java.util.Arrays.stream(table.getSelectedRows()).filter(row -> row < queue.getRowCount())
                .boxed().flatMap(row -> queue.members(row).stream()).distinct().toList();
    }

    private Batch selectedHeader() {
        int row = table.getSelectedRow();
        return table.getSelectedRowCount() == 1 && row >= 0 && row < queue.getRowCount() ? queue.header(row) : null;
    }

    private List<Task> selectedBatches() {
        return selected().stream().map(task -> task.batch).filter(java.util.Objects::nonNull).distinct()
                .flatMap(batch -> batch.tasks.stream()).toList();
    }

    private void filter() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        int state = stateFilter.getSelectedIndex();
        queue.filter(task -> {
            boolean matches = switch (state) {
                    case 1 -> task.started;
                    case 2 -> task.state == State.WAITING || task.state == State.RETRY_WAIT;
                    case 3 -> task.state == State.PAUSED;
                    case 4 -> task.state == State.FAILED;
                    case 5 -> task.state == State.SUCCEEDED;
                    case 6 -> task.state == State.SKIPPED;
                    case 7 -> task.state == State.CANCELLED;
                    case 8 -> task.result != null && !task.result.warnings().isEmpty();
                    default -> true;
                };
            return matches && (query.isBlank() || (task.song.title() + " " + task.song.artistText() + " "
                        + task.song.album() + " " + task.sourceName() + " " + task.status + " "
                        + (task.output == null ? task.directory : task.output)).toLowerCase(Locale.ROOT).contains(query));
        });
        updateActions();
    }

    private void updateActions() {
        var selection = selected();
        boolean header = selectedHeader() != null;
        resume.setText(header ? "继续本批" : "继续所选");
        retry.setText(header ? "重试失败任务" : "重试所选");
        cancel.setText(header ? "取消整批" : "取消所选");
        resume.setEnabled(signedIn && selection.stream().anyMatch(task -> task.state == State.PAUSED && task.session != null));
        retry.setEnabled(signedIn && selection.stream().anyMatch(task -> task.session != null
                && (task.state == State.FAILED || !header && task.state == State.CANCELLED)));
        cancel.setEnabled(selection.stream().anyMatch(task -> !task.finished()));

        long running = queue.tasks().stream().filter(task -> task.started).count();
        long failed = queue.tasks().stream().filter(task -> task.state == State.FAILED).count();
        long completed = queue.tasks().stream().filter(task -> task.state == State.SUCCEEDED).count();
        long waiting = queue.tasks().stream().filter(task -> task.state == State.WAITING || task.state == State.RETRY_WAIT).count();
        long paused = queue.tasks().stream().filter(task -> task.state == State.PAUSED).count();

        if (queue.tasks().isEmpty()) {
            summary.setText("暂无下载任务");
            summary.setToolTipText(null);
        } else {
            var counts = new StringBuilder("共 " + queue.tasks().size() + " 个任务");
            long[] values = {running, waiting, paused, completed, failed,
                    queue.tasks().stream().filter(task -> task.state == State.SKIPPED).count(),
                    queue.tasks().stream().filter(task -> task.state == State.CANCELLED).count()};
            String[] labels = {"进行中", "等待", "暂停", "完成", "失败", "跳过", "取消"};
            for (int i = 0; i < values.length; i++) {
                if (values[i] > 0) counts.append("  ·  ").append(values[i]).append(" ").append(labels[i]);
            }
            summary.setText(counts.toString());
            summary.setToolTipText(counts.toString());
        }

        recovery.setEnabled(signedIn && paused > 0);
        pause.setText(queue.manager.paused() ? "继续队列" : "暂停队列");
        pause.setToolTipText(queue.manager.paused() ? "继续启动等待中的任务" : "暂停启动新任务");

        var warnText = !queue.manager.warning().isBlank() ? queue.manager.warning()
                : scheduled() ? "将于 " + startTime + " 开始下载"
                : queue.manager.paused() ? "队列已暂停，正在下载的歌曲将继续完成" : "";
        warning.setText(warnText);
        warning.setToolTipText(warnText.isBlank() ? null : warnText);
        warningBanner.setVisible(!warnText.isBlank());

        if (!meter.isRunning()) {
            if (running > 0) {
                queue.stats.resume();
                sample();
                meter.start();
            } else {
                volume.setText(DownloadStats.progress(queue.tasks(), 0, false, true));
            }
        }
        showStatus(header ? "已选本批 " + selection.size() + " 首歌曲" : selection.size() == 1
                ? (selection.get(0).output == null ? selection.get(0).directory.toString() : selection.get(0).output.toString())
                : selection.isEmpty() ? "显示 " + queue.filtered().size() + " 个任务" : "已选 " + selection.size() + " 个任务");
    }

    private void showMore() {
        var menu = menu();
        menu.show(more, 0, -menu.getPreferredSize().height - 4);
    }

    private JPopupMenu menu() {
        var menu = new JPopupMenu();
        var selection = selected();
        var header = selectedHeader();
        boolean waiting = selection.stream().anyMatch(task -> task.state == State.WAITING || task.state == State.RETRY_WAIT);
        if (header == null) {
            add(menu, "暂停所选待下载任务", waiting, () -> queue.manager.pause(selected()));
            add(menu, "优先下载所选", !selection.isEmpty(), () -> queue.manager.prioritize(selected(), true));
        }
        add(menu, "移至等待队列末尾", !selection.isEmpty(), () -> queue.manager.prioritize(selected(), false));
        menu.addSeparator();
        boolean batch = selection.stream().anyMatch(task -> task.batch != null);
        if (batch) add(menu, "优先下载本批", true, () -> queue.manager.prioritize(selectedBatches(), true));
        add(menu, "暂停本批待下载任务", batch, () -> queue.manager.pause(selectedBatches()));
        add(menu, "继续本批任务", signedIn && batch, () -> queue.manager.resume(selectedBatches()));
        add(menu, "重试本批失败任务", signedIn && batch, () -> queue.manager.retry(selectedBatches().stream().filter(task -> task.state == State.FAILED).toList()));
        add(menu, "取消整批", batch, () -> queue.manager.cancel(selectedBatches()));
        if (header == null) add(menu, "重新选择音质", signedIn && selection.size() == 1 && selection.get(0).finished(), () -> chooseQuality.accept(selected().get(0)));
        menu.addSeparator();
        add(menu, "打开目录", !selection.isEmpty(), this::openDirectory);
        add(menu, header == null ? "查看结果详情" : "查看本批结果",
                header == null ? selection.size() == 1 : header.remaining == 0, this::details);
        add(menu, "复制所选结果", !selection.isEmpty(), () -> copy(false));
        add(menu, "复制所选文件路径", selection.stream().anyMatch(task -> task.output != null), () -> copy(true));
        add(menu, "导出当前结果", !queue.filtered().isEmpty(), this::export);
        add(menu, "清除已结束任务", queue.tasks().stream().anyMatch(Task::finished), queue::clearFinished);
        return menu;
    }

    private static void add(JPopupMenu menu, String text, boolean enabled, Runnable action) {
        var item = new JMenuItem(text);
        item.setEnabled(enabled);
        item.addActionListener(event -> action.run());
        menu.add(item);
    }

    private void details() {
        var batch = selectedHeader();
        if (batch != null) {
            if (batch.remaining == 0) new BatchResultDialog(SwingUtilities.getWindowAncestor(this),
                    queue.manager.batchResult(batch), false).setVisible(true);
            return;
        }
        var selection = selected();
        if (selection.size() != 1) return;
        var task = selection.get(0);
        String message = task.song.title() + "\n" + task.song.artistText() + "\n来源：" + task.sourceName()
                + "\n音质：" + task.quality + "\n状态：" + task.status + "\n尝试次数：" + task.attempts
                + "\n文件：" + (task.output == null ? task.directory : task.output)
                + (task.result == null ? "" : "\n" + task.result.warningText()
                + task.result.additionalFiles().stream().map(path -> "\n" + path).collect(java.util.stream.Collectors.joining()));
        var area = new JTextArea(message, 14, 52);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        area.setFont(UIManager.getFont("Label.font"));
        JOptionPane.showMessageDialog(this, UiStyle.scrollPane(area), "下载结果", JOptionPane.PLAIN_MESSAGE);
    }

    private void copy(boolean pathsOnly) {
        var text = selected().stream().filter(task -> !pathsOnly || task.output != null)
                .map(task -> pathsOnly ? task.output.toString() : task.song.title() + "\t" + task.song.artistText()
                        + "\t" + task.quality + "\t" + task.status + "\t" + (task.output == null ? "" : task.output))
                .collect(java.util.stream.Collectors.joining("\n"));
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        showStatus("已复制到剪贴板");
    }

    private void export() {
        var chooser = new JFileChooser(defaultDirectory.get().toFile());
        chooser.setDialogTitle("导出下载结果");
        chooser.setSelectedFile(new java.io.File("下载结果.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        var target = chooser.getSelectedFile().toPath();
        if (Files.exists(target) && JOptionPane.showConfirmDialog(this, "是否替换已有文件？\n" + target, "导出结果",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        var text = new StringBuilder("\ufeff歌曲,歌手,来源,音质,状态,文件,提示\r\n");
        for (var task : queue.filtered()) {
            text.append(java.util.stream.Stream.of(task.song.title(), task.song.artistText(), task.sourceName(), task.quality.toString(),
                    task.status, task.output == null ? "" : task.output.toString(), task.result == null ? "" : task.result.warningText())
                    .map(DownloadPanel::csv).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        }
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception { Files.writeString(target, text, StandardCharsets.UTF_8); return null; }
            @Override protected void done() {
                try { get(); showStatus("已导出：" + target); }
                catch (Exception exception) { showStatus("导出失败：" + MusicException.describe(exception)); }
            }
        }.execute();
    }

    private static String csv(String value) {
        if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private void openDirectory() {
        var selection = selected();
        var batch = selectedHeader();
        var path = batch != null ? batch.destination.directory() : selection.isEmpty() ? defaultDirectory.get() : selection.get(0).output == null
                ? selection.get(0).directory : selection.get(0).output.getParent();
        openDirectory(path);
    }

    void openDownloadDirectory() { openDirectory(defaultDirectory.get()); }

    private void openDirectory(Path path) {
        if (!Files.isDirectory(path)) { showStatus("目录不存在：" + path); return; }
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception { Desktop.getDesktop().open(path.toFile()); return null; }
            @Override protected void done() {
                try { get(); showStatus(path.toString()); }
                catch (Exception exception) { showStatus("无法打开目录：" + path); }
            }
        }.execute();
    }

    private JComboBox<Long> limitSelector() {
        limits.setName("downloads.speedLimit");
        limits.setToolTipText("所有歌曲共用下载限速");
        UiStyle.comboBox(limits);
        limits.setPreferredSize(new Dimension(126, 34));
        limits.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                     boolean selected, boolean focus) {
                long kb = (long) value;
                String text = limitText(kb);
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        long current = queue.manager.speedLimit() / 1024;
        var model = (DefaultComboBoxModel<Long>) limits.getModel();
        if (model.getIndexOf(current) < 0) model.insertElementAt(current, model.getSize() - 1);
        limits.setSelectedItem(current);
        limits.addActionListener(event -> {
            long selected = (long) limits.getSelectedItem();
            long last = queue.manager.speedLimit() / 1024;
            if (selected < 0) {
                var input = new JSpinner(new SpinnerNumberModel((int) (last > 0 ? last : 1024), 1, 1048576, 1));
                input.setEditor(new JSpinner.NumberEditor(input, "0"));
                if (JOptionPane.showConfirmDialog(this, new Object[]{"下载限速（KB/s）", input}, "自定义限速",
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
                    limits.setSelectedItem(last);
                    return;
                }
                try { input.commitEdit(); }
                catch (java.text.ParseException error) {
                    limits.setSelectedItem(last);
                    showStatus("请输入 1 至 1048576 之间的整数");
                    return;
                }
                selected = ((Number) input.getValue()).longValue();
                if (model.getIndexOf(selected) < 0) model.insertElementAt(selected, model.getSize() - 1);
                limits.setSelectedItem(selected);
            }
            if (selected != last) queue.manager.setSpeedLimit(selected * 1024);
        });
        return limits;
    }

    private void sample() {
        var stats = queue.stats;
        var tasks = queue.tasks();
        long bytes = queue.manager.transferredBytes();
        stats.sample(System.nanoTime(), bytes, tasks);
        boolean running = tasks.stream().anyMatch(task -> task.started);
        speed.setText(FileSize.format(running ? stats.speed() : 0) + "/s");
        chart.values = stats.history();
        chart.setToolTipText(stats.tooltip());
        speed.setToolTipText(chart.getToolTipText());
        chart.repaint();
        volume.setText(DownloadStats.progress(tasks, stats.speed(), queue.manager.paused(), true));
        volume.setToolTipText(volume.getText());
        table.repaint();
        if (!running && java.util.Arrays.stream(chart.values).allMatch(v -> v == 0)) {
            meter.stop();
        }
    }

    private static final class Sparkline extends JComponent {
        private long[] values = new long[0];

        Sparkline() {
            setName("downloads.speedChart");
            setPreferredSize(new Dimension(148, 32));
            setToolTipText("最近 30 秒");
        }

        @Override protected void paintComponent(Graphics g) {
            var draw = (Graphics2D) g.create();
            draw.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int bottom = getHeight() - 3;
            draw.setColor(DarkTheme.BORDER);
            draw.drawLine(0, bottom, getWidth(), bottom);
            long max = java.util.Arrays.stream(values).max().orElse(0);
            if (max > 0) {
                var line = new java.awt.geom.Path2D.Double();
                line.moveTo(0, bottom);
                for (int i = 0; i < values.length; i++) {
                    double x = (getWidth() - 1) * (1 - (values.length - 1 - i) / 60.0);
                    line.lineTo(x, bottom - (bottom - 2) * ((double) values[i] / max));
                }
                draw.setColor(DarkTheme.PRIMARY_HOVER);
                draw.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                draw.draw(line);
                line.lineTo(getWidth(), bottom);
                draw.setColor(new Color(DarkTheme.PRIMARY.getRGB() & 0xffffff | 0x32000000, true));
                draw.fill(line);
            }
            draw.dispose();
        }
    }

    private void showStatus(String text) {
        status.setText(text);
        status.setToolTipText(text.isBlank() ? null : text);
    }

    private static final class QualityCellRenderer implements TableCellRenderer {
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        private final UiStyle.PillLabel pill = new UiStyle.PillLabel("", DarkTheme.MUTED, DarkTheme.ELEVATED);

        QualityCellRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(11, 10, 11, 6));
            panel.add(pill);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            pill.setText(value == null ? "" : value.toString());
            panel.setToolTipText(pill.getText());
            panel.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            return panel;
        }
    }

    private static final class ProgressCellRenderer implements TableCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout(8, 0));
        private final JProgressBar bar = new JProgressBar(0, 100);
        private final JLabel percent = new JLabel();

        ProgressCellRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(18, 12, 18, 12));
            bar.setPreferredSize(new Dimension(90, 6));
            bar.setMinimumSize(new Dimension(12, 6));
            bar.setBorderPainted(false);
            percent.setFont(percent.getFont().deriveFont(12f));
            percent.setForeground(DarkTheme.MUTED);
            percent.setPreferredSize(new Dimension(36, 16));
            percent.setHorizontalAlignment(SwingConstants.RIGHT);
            panel.add(bar, BorderLayout.CENTER);
            panel.add(percent, BorderLayout.EAST);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            int p = value instanceof Number n ? Math.max(0, Math.min(100, n.intValue())) : 0;
            bar.setValue(p);
            percent.setText(p + "%");
            panel.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            return panel;
        }
    }

    private final class TaskStateRenderer implements TableCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout(6, 0));
        private final UiStyle.PillLabel badge = new UiStyle.PillLabel("", DarkTheme.MUTED, DarkTheme.ELEVATED);
        private final JLabel detail = new JLabel();

        private final TableCellRenderer batchLabel = UiStyle.textRenderer();

        TaskStateRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 12));
            detail.setFont(detail.getFont().deriveFont(12f));
            detail.setForeground(DarkTheme.MUTED);
            detail.putClientProperty("html.disable", Boolean.TRUE);
            panel.add(badge, BorderLayout.WEST);
            panel.add(detail, BorderLayout.CENTER);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            if (queue.header(row) != null) {
                return batchLabel.getTableCellRendererComponent(table, value, selected, focus, row, column);
            }
            var task = queue.task(row);
            String shortState;
            Color fg;
            Color bg;
            if (task.started) {
                shortState = "下载中";
                fg = DarkTheme.PRIMARY_HOVER;
                bg = DarkTheme.SELECTION;
            } else {
                switch (task.state) {
                    case SUCCEEDED -> { shortState = "已完成"; fg = DarkTheme.SUCCESS; bg = DarkTheme.SUCCESS_BG; }
                    case FAILED -> { shortState = "失败"; fg = DarkTheme.DANGER; bg = DarkTheme.DANGER_BG; }
                    case PAUSED -> { shortState = "已暂停"; fg = DarkTheme.WARNING; bg = DarkTheme.WARNING_BG; }
                    case SKIPPED -> { shortState = "已跳过"; fg = DarkTheme.WARNING; bg = DarkTheme.WARNING_BG; }
                    case CANCELLED -> { shortState = "已取消"; fg = DarkTheme.MUTED; bg = DarkTheme.ELEVATED; }
                    case RETRY_WAIT -> { shortState = "待重试"; fg = DarkTheme.WARNING; bg = DarkTheme.WARNING_BG; }
                    default -> { shortState = "等待中"; fg = DarkTheme.MUTED; bg = DarkTheme.ELEVATED; }
                }
            }
            badge.setText(shortState);
            badge.setColors(fg, bg);
            var statusText = value == null ? "" : value.toString();
            if (task.started && task.totalBytes > 0 && task.receivedBytes > 0 && task.receivedBytes < task.totalBytes) {
                statusText = FileSize.format(task.receivedBytes) + " / " + FileSize.format(task.totalBytes);
            }
            detail.setText(statusText.equals(shortState) ? "" : statusText);
            panel.setToolTipText(statusText);
            panel.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            return panel;
        }
    }
}
