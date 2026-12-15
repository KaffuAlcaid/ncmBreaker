package com.ncmbreaker.ui.music;

import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.app.AppSettingsStore.Option;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.download.DownloadManager.State;
import com.ncmbreaker.download.DownloadManager.Task;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.BooleanSupplier;
import javax.swing.Timer;

final class DownloadBackground implements AutoCloseable {
    private final JFrame owner;
    private final AppSettingsStore settings;
    private final DownloadQueue queue;
    private final DownloadPanel panel;
    private final Runnable exit;
    private final BooleanSupplier busy;
    private final Timer timer = new Timer(750, e -> tick());
    private final MenuItem pause = new MenuItem("暂停队列");
    private final Set<Task> active = new HashSet<>();
    private TrayIcon tray;
    private Taskbar taskbar;
    private int lastProgress = -1;
    private LocalDateTime start;
    private static final String NONE = "不执行操作";
    private String after = NONE;
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private boolean countdown;
    private boolean closed;

    DownloadBackground(JFrame owner, AppSettingsStore settings, DownloadQueue queue, DownloadPanel panel,
                       Runnable exit, BooleanSupplier busy) {
        this.owner = owner;
        this.settings = settings;
        this.queue = queue;
        this.panel = panel;
        this.exit = exit;
        this.busy = busy;
        if (Taskbar.isTaskbarSupported()) {
            var system = Taskbar.getTaskbar();
            if (system.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) taskbar = system;
        }
        if (SystemTray.isSupported()) installTray();
        queue.addTableModelListener(e -> observe());
        observe();
        timer.start();
    }

    private static MenuItem action(String label, Runnable runnable) {
        var item = new MenuItem(label);
        item.addActionListener(e -> runnable.run());
        return item;
    }

    private void installTray() {
        var menu = new PopupMenu();
        menu.add(action("显示主窗口", this::restore));
        menu.addSeparator();
        pause.addActionListener(e -> panel.togglePause());
        menu.add(pause);
        var limits = new Menu("下载限速");
        for (long value : DownloadPanel.LIMITS) {
            limits.add(action(DownloadPanel.limitText(value), () -> {
                if (value < 0) restore();
                panel.selectLimit(value);
            }));
        }
        menu.add(limits);
        menu.add(action("打开下载目录", panel::openDownloadDirectory));
        menu.addSeparator();
        menu.add(action("退出", exit));
        var icon = new TrayIcon(UiIcons.createAppIcon(32), "NCM Breaker", menu);
        icon.setImageAutoSize(true);
        icon.addActionListener(event -> restore());
        icon.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getButton() == MouseEvent.BUTTON1) restore();
            }
        });
        try {
            SystemTray.getSystemTray().add(icon);
            tray = icon;
        } catch (AWTException | SecurityException ignored) { }
    }

    boolean hideOnClose() {
        if (tray == null || !settings.option(Option.CLOSE_TO_TRAY)) return false;
        owner.setVisible(false);
        return true;
    }

    private void restore() {
        owner.setExtendedState(owner.getExtendedState() & ~Frame.ICONIFIED);
        owner.setVisible(true);
        owner.toFront();
    }

    void configure() {
        var close = new JCheckBox("关闭主窗口时最小化到系统托盘", tray != null && settings.option(Option.CLOSE_TO_TRAY));
        var notify = new JCheckBox("下载完成后发送系统通知", tray != null && settings.option(Option.DOWNLOAD_NOTIFY));
        close.setEnabled(tray != null);
        notify.setEnabled(tray != null);
        var scheduled = new JCheckBox("定时开始下载", start != null);
        var time = new JSpinner(new SpinnerDateModel());
        time.setEditor(new JSpinner.DateEditor(time, "HH:mm"));
        var selected = start == null ? LocalDateTime.now().plusMinutes(30) : start;
        time.setValue(Date.from(selected.atZone(ZoneId.systemDefault()).toInstant()));
        time.setEnabled(scheduled.isSelected());
        scheduled.addActionListener(e -> time.setEnabled(scheduled.isSelected()));
        var actions = new JComboBox<>(WINDOWS ? new String[]{NONE, "退出程序", "睡眠", "关机"}
                : new String[]{NONE, "退出程序"});
        UiStyle.comboBox(actions);
        actions.setSelectedItem(after);
        var clock = new JPanel(new GridLayout(1, 2, 8, 0));
        clock.add(scheduled);
        clock.add(time);
        Object[] fields = {close, notify, new JSeparator(), clock, "到点启动等待中的任务，正在下载的歌曲将继续完成。",
                "本次下载完成后", actions, "定时和完成操作仅本次有效，退出程序后取消。"};
        if (JOptionPane.showOptionDialog(owner, fields, "后台下载", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"保存", "取消"}, "保存") != 0) return;
        try { time.commitEdit(); }
        catch (java.text.ParseException e) { JOptionPane.showMessageDialog(owner, "请输入有效的开始时间"); return; }
        settings.setOption(Option.CLOSE_TO_TRAY, close.isSelected());
        settings.setOption(Option.DOWNLOAD_NOTIFY, notify.isSelected());
        after = (String) actions.getSelectedItem();
        if (scheduled.isSelected()) {
            var now = LocalDateTime.now();
            start = LocalDateTime.ofInstant(((Date) time.getValue()).toInstant(), ZoneId.systemDefault())
                    .withSecond(0).withNano(0);
            start = now.toLocalDate().atTime(start.toLocalTime());
            if (!start.isAfter(now)) start = start.plusDays(1);
            panel.schedule(start.format(DateTimeFormatter.ofPattern("MM-dd HH:mm")));
        } else if (start != null) {
            start = null;
            panel.schedule(null);
        }
    }

    private void observe() {
        if (closed) return;
        for (var t : queue.tasks()) if (!t.finished() && t.state != State.PAUSED) active.add(t);
    }

    private void tick() {
        if (closed) return;
        if (start != null) {
            if (!panel.scheduled()) start = null;
            else if (!LocalDateTime.now().isBefore(start)) {
                start = null;
                panel.schedule(null);
            }
        }
        int running = 0;
        long progress = 0;
        for (var t : active) {
            if (t.started) running++;
            progress += t.finished() ? 100 : t.progress();
        }
        if (tray != null) {
            pause.setLabel(queue.manager.paused() ? "继续队列" : "暂停队列");
            tray.setToolTip("NCM Breaker" + (running > 0 ? "\n正在下载 " + running + " 首  ·  "
                    + FileSize.format(queue.stats.speed()) + "/s" : queue.manager.paused() ? "\n队列已暂停" : ""));
        }
        int percent = active.isEmpty() || running == 0 ? -1 : (int) (progress / active.size());
        if (taskbar != null && owner.isShowing() && percent != lastProgress) {
            try { taskbar.setWindowProgressValue(owner, percent); lastProgress = percent; }
            catch (UnsupportedOperationException | IllegalStateException ignored) { taskbar = null; }
        }
        if (active.isEmpty() || queue.hasPendingTasks() || active.stream().anyMatch(t -> !t.finished())) return;
        long done = active.stream().filter(t -> t.state == State.SUCCEEDED).count();
        long failed = active.stream().filter(t -> t.state == State.FAILED).count();
        boolean cancelled = active.stream().anyMatch(t -> t.state == State.CANCELLED);
        active.clear();
        if (tray != null && settings.option(Option.DOWNLOAD_NOTIFY) && done + failed > 0) {
            tray.displayMessage("下载任务已结束", "已完成 " + done + " 首，失败 " + failed + " 首",
                    failed > 0 ? TrayIcon.MessageType.WARNING : TrayIcon.MessageType.INFO);
        }
        String action = after;
        after = NONE;
        if (!action.equals(NONE) && done > 0 && failed == 0 && !cancelled && !busy.getAsBoolean()
                && queue.tasks().stream().allMatch(Task::finished)
                && queue.manager.warning().isBlank() && !countdown) confirm(action);
    }

    private void confirm(String action) {
        countdown = true;
        var pane = new JOptionPane("", JOptionPane.INFORMATION_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, new Object[]{"取消"}, "取消");
        var dialog = pane.createDialog(owner, "下载完成");
        dialog.setAlwaysOnTop(true);
        long deadline = System.nanoTime() + 30_000_000_000L;
        boolean[] proceed = {false};
        var clock = new Timer(250, event -> {
            long left = (deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L;
            if (closed || !active.isEmpty() || busy.getAsBoolean() || queue.hasPendingTasks()) dialog.dispose();
            else if (left <= 0) { proceed[0] = true; dialog.dispose(); }
            else pane.setMessage("下载已完成，将在 " + left + " 秒后" + action);
        });
        pane.setMessage("下载已完成，将在 30 秒后" + action);
        dialog.pack();
        clock.start();
        dialog.setVisible(true);
        clock.stop();
        countdown = false;
        if (!proceed[0] || closed || queue.hasPendingTasks() || busy.getAsBoolean()) return;
        if (action.equals("退出程序")) { exit.run(); return; }
        var system = Path.of(System.getenv("SystemRoot"), "System32");
        try {
            if (action.equals("关机")) new ProcessBuilder(system.resolve("shutdown.exe").toString(), "/s", "/t", "0").start();
            else new ProcessBuilder(system.resolve("WindowsPowerShell/v1.0/powershell.exe").toString(),
                    "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command",
                    "Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.Application]::SetSuspendState('Suspend',$false,$false)").start();
        } catch (IOException error) {
            JOptionPane.showMessageDialog(owner, "无法执行" + action + "：" + error.getMessage());
        }
    }

    @Override public void close() {
        closed = true;
        timer.stop();
        if (tray != null) SystemTray.getSystemTray().remove(tray);
        tray = null;
    }
}
