package com.ncmbreaker.ui.support;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.app.AppSettingsStore.Option;
import com.ncmbreaker.app.AppVersion;
import com.ncmbreaker.app.ApplicationPaths;
import com.ncmbreaker.app.UpdateChecker;
import com.ncmbreaker.app.UpdateChecker.ReleaseInfo;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public final class AboutDialog extends JDialog {
    private final JLabel updateStatus = new JLabel();
    private final JButton checkButton = UiStyle.button("检查更新", UiIcons.refresh());
    private final JButton downloadButton = UiStyle.primaryButton("前往下载", UiIcons.externalLink());
    private final Consumer<ReleaseInfo> onReleaseFound;
    private ReleaseInfo latestRelease;
    private SwingWorker<ReleaseInfo, Void> checkWorker;

    public AboutDialog(Window owner, AppSettingsStore settings, ReleaseInfo cachedRelease,
                       Runnable stopAutomaticCheck, Consumer<ReleaseInfo> onReleaseFound) {
        super(owner, "关于 NCM Breaker", ModalityType.APPLICATION_MODAL);
        this.latestRelease = cachedRelease;
        this.onReleaseFound = onReleaseFound;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        var root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(DarkTheme.WINDOW);
        root.setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));

        // Top identity row
        var header = new JPanel(new BorderLayout(14, 0));
        header.setOpaque(false);
        var icon = new JLabel(new ImageIcon(UiIcons.createAppIcon(48)));
        header.add(icon, BorderLayout.WEST);

        var titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));

        var nameRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        nameRow.setOpaque(false);
        nameRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        var nameLabel = new JLabel("NCM Breaker");
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 17f));
        nameLabel.setForeground(DarkTheme.TEXT);
        nameRow.add(nameLabel);
        var versionBadge = new UiStyle.PillLabel("v" + AppVersion.current(), DarkTheme.PRIMARY_HOVER, DarkTheme.SELECTION);
        nameRow.add(versionBadge);
        titleBox.add(nameRow);
        titleBox.add(Box.createVerticalStrut(4));

        var descLabel = new JLabel("网易云音乐下载、歌单同步与本地 NCM 转换工具");
        descLabel.setForeground(DarkTheme.MUTED);
        descLabel.setFont(descLabel.getFont().deriveFont(12.5f));
        descLabel.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
        descLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleBox.add(descLabel);

        header.add(titleBox, BorderLayout.CENTER);
        root.add(header, BorderLayout.NORTH);

        // Info card
        var card = UiStyle.card(new GridBagLayout());
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        var appDir = ApplicationPaths.directory();
        addInfoRow(card, 0, "开源许可", "MIT License · KaffuAlcaid", null);
        addInfoRow(card, 1, "运行环境", "Java " + Runtime.version().feature() + " (" + System.getProperty("os.arch", "") + ")", null);
        addInfoRow(card, 2, "数据目录", elidePath(appDir.toString(), 38), appDir.toString());

        var gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(6, 0, 2, 14);
        var statusKey = new JLabel("版本状态");
        statusKey.setForeground(DarkTheme.MUTED);
        statusKey.setFont(statusKey.getFont().deriveFont(12.5f));
        card.add(statusKey, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(6, 0, 2, 0);
        updateStatus.setFont(updateStatus.getFont().deriveFont(12.5f));
        updateStatus.putClientProperty("html.disable", Boolean.TRUE);
        var statusRow = new JPanel(new BorderLayout(8, 0));
        statusRow.setOpaque(false);
        statusRow.add(updateStatus, BorderLayout.CENTER);
        statusRow.add(downloadButton, BorderLayout.EAST);
        card.add(statusRow, gbc);

        var automatic = new JCheckBox("启动时自动检查更新（每 24 小时最多一次）", settings.option(Option.AUTO_CHECK_UPDATES));
        automatic.setOpaque(false);
        automatic.addActionListener(event -> {
            settings.setOption(Option.AUTO_CHECK_UPDATES, automatic.isSelected());
            if (!automatic.isSelected()) stopAutomaticCheck.run();
        });
        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        card.add(automatic, gbc);

        root.add(card, BorderLayout.CENTER);

        // Footer actions
        var footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);

        var leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);
        var openConfigBtn = UiStyle.button("配置目录", UiIcons.folder());
        openConfigBtn.setToolTipText("打开 session 与 config 所在目录：" + appDir);
        openConfigBtn.addActionListener(event -> openDirectory(appDir));
        var githubBtn = UiStyle.button("GitHub 主页", UiIcons.externalLink());
        githubBtn.addActionListener(event -> browse(UpdateChecker.PROJECT_URI));
        leftActions.add(openConfigBtn);
        leftActions.add(githubBtn);
        footer.add(leftActions, BorderLayout.WEST);

        var rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.setOpaque(false);
        downloadButton.addActionListener(event -> browse(latestRelease.url()));
        checkButton.addActionListener(event -> {
            stopAutomaticCheck.run();
            triggerCheck();
        });
        var closeBtn = UiStyle.button("关闭");
        closeBtn.addActionListener(event -> dispose());
        rightActions.add(checkButton);
        rightActions.add(closeBtn);
        footer.add(rightActions, BorderLayout.EAST);

        root.add(footer, BorderLayout.SOUTH);

        applyReleaseState(cachedRelease);

        setContentPane(root);
        setResizable(false);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                if (checkWorker != null) checkWorker.cancel(true);
            }
        });
        pack();
        setMinimumSize(new Dimension(470, getHeight()));
        setSize(Math.max(470, getWidth()), getHeight());
        setLocationRelativeTo(owner);
    }

    private void applyReleaseState(ReleaseInfo info) {
        this.latestRelease = info;
        downloadButton.setVisible(info != null && info.updateAvailable());
        checkButton.setText(info == null ? "检查更新" : "重新检查");
        if (info == null) {
            updateStatus.setForeground(DarkTheme.MUTED);
            updateStatus.setText("点击“检查更新”获取最新版本信息");
        } else if (info.updateAvailable()) {
            updateStatus.setForeground(DarkTheme.SUCCESS);
            updateStatus.setText("发现新版本 " + info.tagName());
        } else {
            updateStatus.setForeground(DarkTheme.TEXT);
            updateStatus.setText("当前已是最新版本（v" + AppVersion.current() + "）");
        }
    }

    private void triggerCheck() {
        if (checkWorker != null) return;
        checkButton.setEnabled(false);
        downloadButton.setVisible(false);
        updateStatus.setForeground(DarkTheme.MUTED);
        updateStatus.setToolTipText(null);
        updateStatus.setText("正在检查更新…");
        checkWorker = new SwingWorker<>() {
            @Override protected ReleaseInfo doInBackground() throws Exception {
                return UpdateChecker.checkLatest();
            }
            @Override protected void done() {
                checkWorker = null;
                if (!isDisplayable()) return;
                checkButton.setEnabled(true);
                try {
                    var info = get();
                    applyReleaseState(info);
                    pack();
                    if (onReleaseFound != null) onReleaseFound.accept(info);
                } catch (CancellationException ignored) {
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    var cause = exception.getCause();
                    var detail = cause == null || cause.getMessage() == null ? "请检查网络后重试" : cause.getMessage();
                    updateStatus.setForeground(DarkTheme.WARNING);
                    updateStatus.setText(detail);
                    updateStatus.setToolTipText(detail);
                }
            }
        };
        checkWorker.execute();
    }

    private void addInfoRow(JPanel panel, int row, String key, String value, String tooltip) {
        var gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(row == 0 ? 2 : 5, 0, 5, 14);
        var kLabel = new JLabel(key);
        kLabel.setForeground(DarkTheme.MUTED);
        kLabel.setFont(kLabel.getFont().deriveFont(12.5f));
        panel.add(kLabel, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(row == 0 ? 2 : 5, 0, 5, 0);
        var vLabel = new JLabel(value);
        vLabel.setForeground(DarkTheme.TEXT);
        vLabel.setFont(vLabel.getFont().deriveFont(12.5f));
        vLabel.putClientProperty("html.disable", Boolean.TRUE);
        if (tooltip != null) vLabel.setToolTipText(tooltip);
        panel.add(vLabel, gbc);
    }

    private void openDirectory(Path dir) {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                Files.createDirectories(dir);
                Desktop.getDesktop().open(dir.toFile());
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                } catch (Exception ignored) {
                    JOptionPane.showMessageDialog(AboutDialog.this,
                            "目录路径：\n" + dir, "配置目录", JOptionPane.INFORMATION_MESSAGE);
                }
            }
        }.execute();
    }

    private void browse(URI uri) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
                return;
            }
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
        }
        JOptionPane.showMessageDialog(this, "请在浏览器中打开：\n" + uri, "打开链接", JOptionPane.INFORMATION_MESSAGE);
    }

    private static String elidePath(String text, int max) {
        if (text.length() <= max) return text;
        int tail = Math.max(10, max / 3);
        return text.substring(0, max - tail - 1) + "…" + text.substring(text.length() - tail);
    }
}
