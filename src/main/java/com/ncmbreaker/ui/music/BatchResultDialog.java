package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.util.stream.Collectors;
import static com.ncmbreaker.download.DownloadManager.State.*;

final class BatchResultDialog extends JDialog {
    private boolean showFailures;

    BatchResultDialog(Window owner, DownloadManager.BatchResult result) {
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
        if (result.count(SKIPPED) > 0) summary.append("，跳过已有文件 ").append(result.count(SKIPPED)).append(" 首");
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

        if (failed > 0) {
            var reasons = result.tasks().stream().filter(task -> task.state() == FAILED).map(task -> {
                var song = task.song();
                var artist = song.artistText().isBlank() ? "未知歌手" : song.artistText();
                return artist + " - " + song.title() + "：" + task.message();
            }).collect(Collectors.joining("\n\n"));
            var details = text(reasons);
            details.setFocusable(true);
            details.setCaretPosition(0);
            details.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

            var detailCard = UiStyle.card(new BorderLayout());
            var scroll = UiStyle.scrollPane(details);
            scroll.getViewport().setBackground(DarkTheme.SURFACE);
            scroll.setPreferredSize(new Dimension(480, 200));
            scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            detailCard.add(scroll, BorderLayout.CENTER);
            detailCard.setVisible(false);

            var disclosure = new JToggleButton("查看失败原因 (" + failed + ")", UiIcons.chevronRight());
            disclosure.setName("batch.failureDetails");
            disclosure.setHorizontalAlignment(SwingConstants.LEFT);
            UiStyle.button(disclosure);
            disclosure.addActionListener(event -> {
                detailCard.setVisible(disclosure.isSelected());
                disclosure.setIcon(disclosure.isSelected() ? UiIcons.chevronDown() : UiIcons.chevronRight());
                pack();
                setLocationRelativeTo(owner);
            });
            var failurePanel = new JPanel(new BorderLayout(0, 8));
            failurePanel.setOpaque(false);
            failurePanel.add(disclosure, BorderLayout.NORTH);
            failurePanel.add(detailCard, BorderLayout.CENTER);
            root.add(failurePanel, BorderLayout.CENTER);
        }

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        if (failed > 0) {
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
