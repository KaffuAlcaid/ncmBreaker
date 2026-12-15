package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.download.DownloadManager.TaskResult;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.netease.music.AudioQuality;
import java.util.List;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.util.stream.Collectors;
import static com.ncmbreaker.download.DownloadManager.State.*;

final class BatchResultDialog extends JDialog {
    private boolean showFailures;

    BatchResultDialog(Window owner, DownloadManager.BatchResult result) {
        this(owner, result, true);
    }

    BatchResultDialog(Window owner, DownloadManager.BatchResult result, boolean offerRetry) {
        super(owner, "批量下载完成", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        var root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(DarkTheme.WINDOW);
        root.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));

        var summaryCard = UiStyle.card(new BorderLayout(0, 8));
        summaryCard.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        var title = text(result.source().name());
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15.5f));
        summaryCard.add(title, BorderLayout.NORTH);

        long failed = result.count(FAILED);
        var summary = new StringBuilder("已完成 " + result.count(SUCCEEDED) + " 首，失败 " + failed + " 首");
        long cancelled = result.count(CANCELLED);
        if (cancelled > 0) summary.append("，取消 ").append(cancelled).append(" 首");
        var completed = result.tasks().stream().filter(t -> t.state() == SUCCEEDED).toList();
        var fallback = completed.stream().filter(TaskResult::fallback).toList();
        var skipped = result.tasks().stream().filter(t -> t.state() == SKIPPED).toList();
        long below = skipped.stream().filter(TaskResult::belowMinimum).count();
        if (skipped.size() > below) summary.append("，跳过已有文件 ").append(skipped.size() - below).append(" 首");
        if (below > 0) summary.append("\n").append(below).append(" 首低于最低音质，已跳过");
        if (!completed.isEmpty()) {
            var counts = new java.util.EnumMap<AudioQuality, Integer>(AudioQuality.class);
            long bytes = 0;
            for (var task : completed) {
                if (task.actualQuality() != null) counts.merge(task.actualQuality(), 1, Integer::sum);
                if (task.output() != null) bytes += task.output().audioBytes();
            }
            if (!counts.isEmpty()) {
                summary.append("\n").append(counts.entrySet().stream().map(e -> e.getKey() + " " + e.getValue() + " 首")
                        .collect(Collectors.joining("  ·  ")));
                if (bytes > 0) summary.append("  ·  共 ").append(FileSize.format(bytes));
            }
            if (!fallback.isEmpty()) summary.append("\n").append(fallback.size()).append(" 首已回退至其他音质");
        }
        if (result.reused() > 0) summary.append("，复用本地文件 ").append(result.reused()).append(" 首");
        if (result.playlistFile() != null) summary.append("\nM3U8：").append(result.playlistFile());
        if (!result.playlistWarning().isBlank()) summary.append("\n").append(result.playlistWarning());
        long warnings = result.tasks().stream().filter(task -> task.output() != null && !task.output().warnings().isEmpty()).count();
        if (warnings > 0) summary.append("\n").append(warnings).append(" 首存在附加内容提示，可在「下载任务」中查看");
        if (result.skipped() > 0) summary.append("\n另有 ").append(result.skipped()).append(" 首已在队列中，未重复添加");
        int unread = result.source().expectedCount() - result.source().songs().size();
        if (unread > 0) {
            summary.append("\n原").append(result.source().playlist() == null ? "歌单" : result.source().playlist().type())
                    .append("还有 ").append(unread).append(" 首未读取");
        }
        var summaryArea = text(summary.toString());
        summaryArea.setForeground(DarkTheme.MUTED);
        summaryCard.add(summaryArea, BorderLayout.CENTER);
        root.add(summaryCard, BorderLayout.NORTH);

        var disclosures = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        disclosures.setOpaque(false);
        var details = text("");
        details.setFocusable(true);
        details.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        var scroll = UiStyle.scrollPane(details);
        scroll.getViewport().setBackground(DarkTheme.SURFACE);
        scroll.setPreferredSize(new Dimension(480, 180));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVisible(false);
        disclosure(disclosures, scroll, details, "查看失败原因", "batch.failureDetails",
                result.tasks().stream().filter(t -> t.state() == FAILED).toList());
        disclosure(disclosures, scroll, details, "查看回退歌曲", "batch.fallbackDetails", fallback);
        disclosure(disclosures, scroll, details, "查看跳过歌曲", "batch.skippedDetails", skipped);
        if (disclosures.getComponentCount() > 0) {
            var panel = new JPanel(new BorderLayout(0, 8));
            panel.setOpaque(false);
            panel.add(disclosures, BorderLayout.NORTH);
            panel.add(scroll, BorderLayout.CENTER);
            root.add(panel, BorderLayout.CENTER);
        }

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        if (offerRetry && failed > 0) {
            var failures = UiStyle.button("展示失败歌曲");
            failures.setName("batch.showFailures");
            failures.addActionListener(event -> {
                showFailures = true;
                dispose();
            });
            actions.add(failures);
        }
        var confirm = UiStyle.primaryButton("确认");
        confirm.addActionListener(event -> dispose());
        actions.add(confirm);
        root.add(actions, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(confirm);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        pack();
        setMinimumSize(new Dimension(Math.max(460, getWidth()), getHeight()));
        setLocationRelativeTo(owner);
    }

    private void disclosure(JPanel buttons, JScrollPane scroll, JTextArea details,
                            String title, String name, List<TaskResult> tasks) {
        if (tasks.isEmpty()) return;
        var button = new JToggleButton(title + " (" + tasks.size() + ")", UiIcons.chevronRight());
        button.setName(name);
        UiStyle.button(button);
        button.addItemListener(event -> button.setIcon(button.isSelected() ? UiIcons.chevronDown() : UiIcons.chevronRight()));
        button.addActionListener(event -> {
            for (var component : buttons.getComponents()) if (component != button) ((JToggleButton) component).setSelected(false);
            if (button.isSelected()) {
                details.setText(tasks.stream().map(task -> {
                    var song = task.song();
                    var artist = song.artistText().isBlank() ? "未知歌手" : song.artistText();
                    return artist + " - " + song.title() + "：" + (task.fallback()
                            ? task.requestedQuality() + " → " + task.actualQuality() : task.message());
                }).collect(Collectors.joining("\n\n")));
                details.setCaretPosition(0);
            }
            scroll.setVisible(button.isSelected());
            pack();
            setLocationRelativeTo(getOwner());
        });
        buttons.add(button);
    }

    boolean showFailures() { return showFailures; }

    private static JTextArea text(String value) {
        var area = new JTextArea(value, 0, 40);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(UIManager.getFont("Label.font"));
        area.setForeground(DarkTheme.TEXT);
        return area;
    }
}
